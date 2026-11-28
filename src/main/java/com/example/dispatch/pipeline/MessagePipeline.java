package com.example.dispatch.pipeline;

import com.example.dispatch.dispatch.PriorityScorer;
import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.LanguageInfo;
import com.example.dispatch.domain.LocationResolution;
import com.example.dispatch.domain.PriorityBreakdown;
import com.example.dispatch.extraction.ExtractorSelector;
import com.example.dispatch.extraction.LanguageDetector;
import com.example.dispatch.extraction.Summaries;
import com.example.dispatch.extraction.Text;
import com.example.dispatch.geo.Geocoder;
import com.example.dispatch.sim.SimulationEngine;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Per-message pipeline: normalize and detect language, extract fields, geocode, then hand the scored incident to the
 * engine (which deduplicates, persists, assigns and broadcasts). Stages are timed for the load test.
 */
public final class MessagePipeline {
    public static final int MAX_LENGTH = 1000;

    public record Result(Incident incident, boolean duplicate, boolean replayed, Extraction extraction,
                         LocationResolution location, Map<String, Double> stageMs) {}

    public record Preview(Extraction extraction, LocationResolution location, PriorityBreakdown priority) {}

    private final ExtractorSelector extractors;
    private final Geocoder geocoder;
    private final SimulationEngine engine;
    private final LatencyRecorder latency;
    private final Function<String, Optional<Long>> findBySourceKey;
    private final LanguageDetector languages = new LanguageDetector();
    private final ObjectMapper json = new ObjectMapper();
    private final PriorityScorer scorer = new PriorityScorer();
    private final Map<String, Object> keyLocks = new ConcurrentHashMap<>();

    public MessagePipeline(ExtractorSelector extractors, Geocoder geocoder, SimulationEngine engine,
                           LatencyRecorder latency, Function<String, Optional<Long>> findBySourceKey) {
        this.extractors = extractors;
        this.geocoder = geocoder;
        this.engine = engine;
        this.latency = latency;
        this.findBySourceKey = findBySourceKey;
    }

    /**
     * Processes one message. {@code sourceKey} (optional) makes the call idempotent: a retried or streamed message
     * with the same key returns the existing incident instead of creating a second one.
     */
    public Result process(String raw, String sourceKey) {
        String text = validate(raw);
        if (sourceKey == null || sourceKey.isBlank()) return run(text, null);
        Object lock = keyLocks.computeIfAbsent(sourceKey, k -> new Object());
        synchronized (lock) {
            Optional<Long> existing = findBySourceKey.apply(sourceKey);
            if (existing.isPresent()) {
                Incident i = engine.openIncident(existing.get()).orElse(null);
                return new Result(i, false, true, null, null, Map.of());
            }
            return run(text, sourceKey);
        }
    }

    private Result run(String text, String sourceKey) {
        long t0 = System.nanoTime();
        LanguageInfo lang = languages.detect(text);
        long t1 = System.nanoTime();
        Extraction ex = extractors.extract(text);
        long t2 = System.nanoTime();
        LocationResolution loc = geocoder.resolve(ex.location().value(), text);
        long t3 = System.nanoTime();
        Incident draft = toIncident(text, ex, lang, loc, sourceKey);
        SimulationEngine.SubmitResult r = engine.submit(draft, text);
        long t4 = System.nanoTime();

        Map<String, Double> ms = new LinkedHashMap<>();
        ms.put("detect", (t1 - t0) / 1e6);
        ms.put("extract", (t2 - t1) / 1e6);
        ms.put("geocode", (t3 - t2) / 1e6);
        ms.put("engine", (t4 - t3) / 1e6);
        ms.put("total", (t4 - t0) / 1e6);
        latency.record("detect", (t1 - t0) / 1000);
        latency.record("extract", (t2 - t1) / 1000);
        latency.record("geocode", (t3 - t2) / 1000);
        latency.record("engine", (t4 - t3) / 1000);
        latency.record("total", (t4 - t0) / 1000);
        return new Result(r.incident().copy(), r.duplicate(), false, ex, loc, ms);
    }

    /**
     * A report filled in through the quick form: the fields are already structured, so extraction is skipped and the
     * incident goes straight to the engine. Idempotent on {@code sourceKey} like {@link #process}.
     */
    public Result submitStructured(Incident draft, String description, String sourceKey) {
        draft.sourceKey = sourceKey == null || sourceKey.isBlank() ? null : sourceKey;
        Object lock = draft.sourceKey == null ? new Object() : keyLocks.computeIfAbsent(draft.sourceKey, k -> new Object());
        synchronized (lock) {
            if (draft.sourceKey != null) {
                Optional<Long> existing = findBySourceKey.apply(draft.sourceKey);
                if (existing.isPresent()) {
                    return new Result(engine.openIncident(existing.get()).orElse(null), false, true, null, null, Map.of());
                }
            }
            long t0 = System.nanoTime();
            SimulationEngine.SubmitResult r = engine.submit(draft, description);
            double ms = (System.nanoTime() - t0) / 1e6;
            latency.record("engine", (long) (ms * 1000));
            return new Result(r.incident().copy(), r.duplicate(), false, null, null, Map.of("engine", ms, "total", ms));
        }
    }

    /** Progressive extraction for streaming speech: nothing is persisted and no incident is created. */
    public Preview preview(String raw) {
        String text = validate(raw);
        Extraction ex = extractors.extract(text);
        LocationResolution loc = geocoder.resolve(ex.location().value(), text);
        Incident draft = toIncident(text, ex, ex.language(), loc, null);
        draft.createdAt = engine.now();
        return new Preview(ex, loc, scorer.score(draft, engine.now()));
    }

    public static String validate(String raw) {
        if (raw == null || raw.isBlank()) throw new IllegalArgumentException("message text is required");
        String t = Text.canonical(raw);
        if (t.length() > MAX_LENGTH) throw new IllegalArgumentException("message longer than " + MAX_LENGTH + " characters");
        return t;
    }

    Incident toIncident(String text, Extraction ex, LanguageInfo lang, LocationResolution loc, String sourceKey) {
        Incident i = new Incident();
        i.sourceKey = sourceKey;
        i.type = ex.type().value();
        i.severity = ex.severity().value();
        i.people = ex.people().value();
        i.hazards = ex.hazards().isEmpty() ? EnumSet.noneOf(com.example.dispatch.domain.Hazard.class) : EnumSet.copyOf(ex.hazardValues());
        i.vulnerable = ex.vulnerable().isEmpty() ? EnumSet.noneOf(com.example.dispatch.domain.Vulnerable.class) : EnumSet.copyOf(ex.vulnerableValues());
        i.locationPhrase = ex.location().value() != null ? ex.location().value() : loc.matched();
        i.placeId = loc.placeId();
        i.locationName = loc.name();
        i.point = loc.point();
        i.locConfidence = loc.confidence();
        i.uncertaintyM = loc.uncertaintyM();
        i.summary = Summaries.build(i.type, i.severity, i.people, ex.hazardValues(), ex.vulnerableValues(),
                loc.placeId() == null ? ex.location().value() : loc.name());
        i.language = lang.label();
        i.extractor = ex.extractor();
        i.originalText = text;
        Field<String> l = ex.location();
        double locConf = l.value() == null ? loc.confidence() * 0.8 : (l.confidence() + loc.confidence()) / 2;
        i.extractionConfidence = (ex.type().confidence() + ex.severity().confidence() + ex.people().confidence() + locConf) / 4;
        i.extractionJson = toJson(ex, loc);
        return i;
    }

    private String toJson(Extraction ex, LocationResolution loc) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("extraction", ex);
        m.put("location", loc);
        try {
            String s = json.writeValueAsString(m);
            return s.length() > 8000 ? s.substring(0, 8000) : s;
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    public ExtractorSelector extractors() { return extractors; }

    public LatencyRecorder latency() { return latency; }
}
