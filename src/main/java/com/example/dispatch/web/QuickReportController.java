package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.Vulnerable;
import com.example.dispatch.extraction.Summaries;
import com.example.dispatch.pipeline.MessagePipeline;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Quick report: the operator taps the type, the place (map click, place search or the device location), severity,
 * people and hazards. No free text is needed, so nothing has to be extracted and every field is certain.
 */
@RestController
@RequestMapping("/api/incidents")
public class QuickReportController {
    private final DispatchSystem sys;
    private final ObjectMapper json = new ObjectMapper();

    public QuickReportController(DispatchSystem sys) { this.sys = sys; }

    public record QuickReport(@NotNull IncidentType type, @NotNull @Min(1) @Max(5) Integer severity,
                              @Min(1) @Max(500) Integer people, Set<Hazard> hazards, Set<Vulnerable> vulnerable,
                              @Min(12) @Max(14) Double lat, @Min(76) @Max(79) Double lon, @Size(max = 64) String placeId,
                              @Size(max = 500) String note, @Size(max = 64) String messageId) {}

    @PostMapping("/quick")
    public Map<String, Object> quick(@Valid @RequestBody QuickReport q) {
        Incident i = new Incident();
        i.type = q.type();
        i.severity = q.severity();
        i.people = q.people() == null ? 1 : q.people();
        i.hazards = q.hazards() == null || q.hazards().isEmpty() ? EnumSet.noneOf(Hazard.class) : EnumSet.copyOf(q.hazards());
        i.vulnerable = q.vulnerable() == null || q.vulnerable().isEmpty() ? EnumSet.noneOf(Vulnerable.class) : EnumSet.copyOf(q.vulnerable());

        Place place = q.placeId() == null ? null : sys.gazetteer.get(q.placeId());
        if (q.placeId() != null && place == null) throw new ApiException(HttpStatus.BAD_REQUEST, "unknown place " + q.placeId());
        if (q.lat() != null && q.lon() != null) {
            i.point = new GeoPoint(q.lat(), q.lon());
            Place near = place != null ? place : nearest(i.point, 600);
            i.placeId = near == null ? null : near.id();
            i.locationName = near == null ? String.format("%.5f, %.5f", q.lat(), q.lon())
                    : (near.point().distanceTo(i.point) < 80 ? near.name() : "Near " + near.name());
            i.locConfidence = 0.97;
            i.uncertaintyM = 40;
        } else if (place != null) {
            i.point = place.point();
            i.placeId = place.id();
            i.locationName = place.name();
            i.locConfidence = 0.9;
            i.uncertaintyM = place.kind().equals("neighbourhood") ? 900 : 150;
        } else {
            throw new ApiException(HttpStatus.BAD_REQUEST, "choose a place or click the map");
        }
        i.locationPhrase = i.locationName;
        String note = q.note() == null ? "" : q.note().strip();
        i.summary = Summaries.build(i.type, i.severity, i.people, new ArrayList<>(i.hazards), new ArrayList<>(i.vulnerable),
                i.locationName.startsWith("Near ") ? i.locationName : "at " + i.locationName);
        i.originalText = "[quick report] " + i.summary + (note.isEmpty() ? "" : " · note: " + note);
        i.language = "Form";
        i.extractor = "form";
        i.extractionConfidence = 1.0;
        i.extractionJson = extractionJson(i);
        MessagePipeline.Result r = sys.pipeline.submitStructured(i, i.originalText, q.messageId());
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("incident", r.incident() == null ? null : Dtos.incident(r.incident(), sys.engine));
        m.put("duplicate", r.duplicate());
        m.put("replayed", r.replayed());
        return m;
    }

    /** Same JSON shape as the text extractors, so the detail panel renders form reports the same way. */
    private String extractionJson(Incident i) {
        Map<String, Object> ex = new LinkedHashMap<>();
        ex.put("type", Field.of(i.type, 1.0, "form", -1, -1));
        ex.put("severity", Field.of(i.severity, 1.0, "form", -1, -1));
        ex.put("people", Field.of(i.people, 1.0, "form", -1, -1));
        ex.put("hazards", i.hazards.stream().map(h -> Field.of(h, 1.0, "form", -1, -1)).collect(Collectors.toList()));
        ex.put("vulnerable", i.vulnerable.stream().map(v -> Field.of(v, 1.0, "form", -1, -1)).collect(Collectors.toList()));
        ex.put("location", Field.of(i.locationName, 1.0, "form", -1, -1));
        try {
            return json.writeValueAsString(Map.of("extraction", ex));
        } catch (Exception e) {
            return "{}";
        }
    }

    private Place nearest(GeoPoint p, double maxM) {
        Place best = null;
        double bestD = maxM;
        for (Place pl : sys.gazetteer.places()) {
            double d = pl.point().distanceTo(p);
            if (d < bestD) { bestD = d; best = pl; }
        }
        return best;
    }
}
