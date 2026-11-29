package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.persistence.Correction;
import com.example.dispatch.persistence.HistoryFilter;
import com.example.dispatch.persistence.Page;
import com.example.dispatch.pipeline.MessagePipeline;
import com.example.dispatch.sim.ScenarioRunner;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Core REST API: messages, incidents, units, simulation control, scenarios, history, analytics, health, stream. */
@RestController
@RequestMapping("/api")
public class ApiController {
    private final DispatchSystem sys;
    private final SseHub sse;
    private final ScenarioRunner scenarios;

    public ApiController(DispatchSystem sys, SseHub sse, ScenarioRunner scenarios) {
        this.sys = sys;
        this.sse = sse;
        this.scenarios = scenarios;
    }

    public record MessageRequest(@NotBlank @Size(max = MessagePipeline.MAX_LENGTH) String text,
                                 @Size(max = 16) String language, @Size(max = 64) String messageId) {}

    public record PartialRequest(@NotBlank @Size(max = MessagePipeline.MAX_LENGTH) String text,
                                 @Size(max = 64) String sessionId) {}

    public record CorrectionRequest(IncidentType type, @Min(1) @Max(5) Integer severity,
                                    @Min(12) @Max(14) Double lat, @Min(76) @Max(79) Double lon) {}

    public record SpeedRequest(@Min(1) @Max(120) double speed) {}

    // ------------------------------------------------------------------ messages

    @PostMapping("/messages")
    public Map<String, Object> message(@Valid @RequestBody MessageRequest req) {
        MessagePipeline.Result r = sys.pipeline.process(req.text(), req.messageId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("incident", r.incident() == null ? null : Dtos.incident(r.incident(), sys.engine));
        m.put("duplicate", r.duplicate());
        m.put("replayed", r.replayed());
        m.put("extraction", r.extraction());
        m.put("location", r.location());
        m.put("stageMs", r.stageMs());
        return m;
    }

    @PostMapping("/messages/partial")
    public Map<String, Object> partial(@Valid @RequestBody PartialRequest req) {
        MessagePipeline.Preview p = sys.pipeline.preview(req.text());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sessionId", req.sessionId());
        m.put("extraction", p.extraction());
        m.put("location", p.location());
        m.put("priority", p.priority());
        sse.publish("extraction.partial", m);
        return m;
    }

    // ------------------------------------------------------------------ incidents

    @GetMapping("/incidents")
    public List<Map<String, Object>> incidents() {
        return sys.engine.openIncidents().stream().map(i -> Dtos.incident(i, sys.engine)).toList();
    }

    @GetMapping("/incidents/{id}")
    public Map<String, Object> incident(@PathVariable long id) {
        Incident i = sys.engine.openIncident(id)
                .or(() -> sys.daos.tx().read(c -> sys.daos.incidents().findById(c, id)))
                .orElseThrow(() -> ApiException.notFound("incident " + id));
        Map<String, Object> m = Dtos.incident(i, sys.engine);
        sys.daos.tx().read(c -> {
            if (i.factors.isEmpty()) m.put("factors", sys.daos.incidents().findFactors(c, id));
            m.put("events", sys.daos.events().findByIncident(c, id));
            m.put("reports", sys.daos.incidents().findReports(c, id));
            m.put("assignments", sys.daos.assignments().findByIncident(c, id));
            return null;
        });
        m.put("originalText", i.originalText);
        m.put("extractionJson", i.extractionJson);
        return m;
    }

    /** Operator correction of type, severity or location. Every change is logged in operator_corrections. */
    @PatchMapping("/incidents/{id}")
    public Map<String, Object> correct(@PathVariable long id, @Valid @RequestBody CorrectionRequest req) {
        Incident before = sys.engine.openIncident(id).orElseThrow(() -> ApiException.notFound("open incident " + id));
        GeoPoint point = req.lat() != null && req.lon() != null ? new GeoPoint(req.lat(), req.lon()) : null;
        Place near = point == null ? null : nearestPlace(point, 400);
        Incident after = sys.engine.applyCorrection(id, req.type(), req.severity(), point,
                near == null ? null : near.id(), point == null ? null : near != null ? near.name()
                        : String.format("%.5f, %.5f (operator)", point.lat(), point.lon()))
                .orElseThrow(() -> ApiException.notFound("open incident " + id));
        long now = sys.engine.now();
        List<Correction> log = new ArrayList<>();
        if (req.type() != null && req.type() != before.type)
            log.add(new Correction(0, id, "type", before.type.name(), req.type().name(), null, null, now));
        if (req.severity() != null && req.severity() != before.severity)
            log.add(new Correction(0, id, "severity", Integer.toString(before.severity), req.severity().toString(), null, null, now));
        if (point != null) {
            log.add(new Correction(0, id, "location", before.locationName, after.locationName, before.locationPhrase,
                    near == null ? null : near.id(), now));
            if (near != null && before.locationPhrase != null) sys.gazetteer.learn(before.locationPhrase, near.id());
        }
        sys.daos.tx().run(c -> { for (Correction k : log) sys.daos.corrections().insert(c, k); });
        return Dtos.incident(after, sys.engine);
    }

    private Place nearestPlace(GeoPoint p, double maxM) {
        Place best = null;
        double bestD = maxM;
        for (Place pl : sys.gazetteer.places()) {
            double d = pl.point().distanceTo(p);
            if (d < bestD) { bestD = d; best = pl; }
        }
        return best;
    }

    @PostMapping("/incidents/{id}/resolve")
    public Map<String, Object> resolve(@PathVariable long id) {
        return Dtos.incident(sys.engine.resolve(id, "resolved by operator")
                .orElseThrow(() -> ApiException.notFound("open incident " + id)), sys.engine);
    }

    @PostMapping("/incidents/{id}/approve")
    public Map<String, Object> approve(@PathVariable long id) {
        if (!sys.engine.approve(id)) throw new ApiException(HttpStatus.CONFLICT, "no pending recommendation for " + id);
        return Dtos.incident(sys.engine.openIncident(id).orElseThrow(), sys.engine);
    }

    // ------------------------------------------------------------------ units and places

    @GetMapping("/units")
    public List<Map<String, Object>> units() {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Unit u : sys.engine.units()) out.add(Dtos.unitWithRoute(u, sys.engine));
        return out;
    }

    @GetMapping("/places")
    public List<Map<String, Object>> places() {
        return sys.gazetteer.places().stream().map(p -> Map.<String, Object>of("id", p.id(), "name", p.name(),
                "kind", p.kind(), "lat", p.point().lat(), "lon", p.point().lon(), "aliases", p.aliases())).toList();
    }

    // ------------------------------------------------------------------ simulation

    @GetMapping("/sim/state")
    public Map<String, Object> simState() { return Dtos.state(sys.engine.state()); }

    @PostMapping("/sim/{action}")
    public Map<String, Object> sim(@PathVariable String action) {
        switch (action) {
            case "pause" -> sys.engine.pause();
            case "resume" -> sys.engine.resume();
            case "reset" -> { scenarios.cancelAll(); sys.reset(); sse.publish("sim.reset", Map.of()); }
            default -> throw new ApiException(HttpStatus.NOT_FOUND, "unknown action " + action);
        }
        return Dtos.state(sys.engine.state());
    }

    @PostMapping("/sim/speed")
    public Map<String, Object> speed(@Valid @RequestBody SpeedRequest req) {
        sys.engine.setSpeed(req.speed());
        return Dtos.state(sys.engine.state());
    }

    @GetMapping("/scenarios")
    public List<Map<String, Object>> scenarios() {
        return ScenarioRunner.SCENARIOS.values().stream().map(s -> Map.<String, Object>of("name", s.name(),
                "title", s.title(), "description", s.description(), "steps", s.steps().size())).toList();
    }

    @PostMapping("/scenarios/{name}/run")
    public Map<String, Object> runScenario(@PathVariable String name) {
        if (!ScenarioRunner.SCENARIOS.containsKey(name)) throw ApiException.notFound("scenario " + name);
        long ms = scenarios.run(name, err -> sse.publish("toast", Map.of("level", "error", "text", err)));
        return Map.of("scenario", name, "durationMs", ms);
    }

    // ------------------------------------------------------------------ history, analytics, health

    @GetMapping("/history")
    public Page<Map<String, Object>> history(@RequestParam(required = false) IncidentType type,
                                             @RequestParam(required = false) IncidentStatus status,
                                             @RequestParam(required = false) Long from,
                                             @RequestParam(required = false) Long to,
                                             @RequestParam(defaultValue = "0") int page,
                                             @RequestParam(defaultValue = "25") int size) {
        Page<Incident> p = sys.daos.tx().read(c -> sys.daos.incidents().history(c, new HistoryFilter(type, status, from, to, page, size)));
        return new Page<>(p.items().stream().map(i -> Dtos.incident(i, null)).toList(), p.page(), p.size(), p.total());
    }

    @GetMapping("/analytics/summary")
    public Map<String, Object> summary() {
        Map<String, Object> m = sys.daos.tx().read(c -> sys.daos.incidents().summary(c));
        m.put("unitsAvailable", sys.engine.state().unitsAvailable());
        m.put("unitsTotal", sys.engine.state().unitsTotal());
        m.put("pipelineLatency", sys.latency.summary());
        return m;
    }

    @GetMapping("/health")
    public Map<String, Object> health() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("status", "UP");
        m.put("extractor", Map.of("mode", sys.extractors.mode(), "active", sys.extractors.active(),
                "chain", sys.extractors.chain(), "llmConfigured", sys.llmExtractor != null,
                "mlRuntime", Optional.ofNullable(sys.mlExtractor).map(x -> x.model().runtime()).orElse("not bundled")));
        m.put("routing", Map.of("backends", sys.routing.backends(), "lastUsed", sys.routing.name()));
        m.put("assignmentStrategy", sys.engine.strategy().name());
        String url = sys.db.url();
        m.put("database", Map.of("dialect", sys.db.dialect(), "url", url.replaceAll("password=[^;&]*", "password=***"),
                "poolSize", sys.db.poolSize()));
        m.put("sseClients", sse.clients());
        m.put("sim", Dtos.state(sys.engine.state()));
        return m;
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream() { return sse.subscribe(); }
}
