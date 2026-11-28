package com.example.dispatch.extraction;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.LanguageInfo;
import com.example.dispatch.domain.Vulnerable;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;

/**
 * Extraction through the Claude Messages API, called with {@code java.net.http.HttpClient}. The response is
 * constrained by a strict JSON schema ({@code output_config.format}) and then validated again here; evidence quotes
 * are located in the original text so spans stay verifiable. Any failure (no key, timeout, HTTP error, refusal,
 * invalid JSON) throws, and the {@link ExtractorSelector} falls back to the ML model or the rules.
 * Server-side refusal fallback is enabled ({@code fallbacks: "default"}).
 */
public final class LlmExtractor implements Extractor {
    private static final String SYSTEM = """
            You extract structured fields from emergency calls to a Bengaluru dispatch centre. Calls may be in English, \
            Hindi (Devanagari or romanized), Kannada (Kannada script or romanized) or code-mixed. Return only what the \
            caller said or clearly implied. For every field give a confidence between 0 and 1 and an evidence string \
            copied exactly from the message (an empty string if the field is inferred). The location is the place phrase \
            as written, including words like near, opposite, behind, ke paas, hattira. The summary is one short English \
            sentence for the dispatcher.""";

    private final String apiKey;
    private final String model;
    private final String baseUrl;
    private final Duration timeout;
    private final HttpClient http;
    private final ObjectMapper json = new ObjectMapper();
    private final LanguageDetector languages = new LanguageDetector();
    private volatile long disabledUntil;

    public LlmExtractor(String apiKey, String model, String baseUrl, Duration timeout) {
        this.apiKey = apiKey;
        this.model = model;
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override public String name() { return "llm"; }

    @Override
    public boolean available() {
        return apiKey != null && !apiKey.isBlank() && System.currentTimeMillis() >= disabledUntil;
    }

    @Override
    public Extraction extract(String raw) {
        if (!available()) throw new IllegalStateException("LLM extractor not configured");
        String text = Text.canonical(raw);
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(baseUrl + "/v1/messages"))
                    .timeout(timeout)
                    .header("content-type", "application/json")
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2026-10-21")
                    .header("anthropic-beta", "server-side-fallback-2026-07-01")
                    .POST(HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body(text))))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() == 401 || res.statusCode() == 403) disabledUntil = System.currentTimeMillis() + 10 * 60_000;
            else if (res.statusCode() == 429 || res.statusCode() >= 500) disabledUntil = System.currentTimeMillis() + 30_000;
            if (res.statusCode() != 200) throw new IllegalStateException("LLM HTTP " + res.statusCode());
            JsonNode msg = json.readTree(res.body());
            if ("refusal".equals(msg.path("stop_reason").asText())) throw new IllegalStateException("LLM refused");
            String out = null;
            for (JsonNode block : msg.path("content")) {
                if ("text".equals(block.path("type").asText())) out = block.path("text").asText();
            }
            if (out == null) throw new IllegalStateException("LLM returned no text");
            return parse(text, json.readTree(out));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            disabledUntil = System.currentTimeMillis() + 30_000;
            throw new IllegalStateException("LLM call failed: " + e.getMessage(), e);
        }
    }

    private ObjectNode body(String text) {
        ObjectNode b = json.createObjectNode();
        b.put("model", model);
        b.put("max_tokens", 4000);
        b.put("system", SYSTEM);
        b.put("fallbacks", "default");
        ObjectNode oc = b.putObject("output_config");
        oc.put("effort", "low");
        ObjectNode fmt = oc.putObject("format");
        fmt.put("type", "json_schema");
        fmt.set("schema", schema());
        ArrayNode msgs = b.putArray("messages");
        ObjectNode m = msgs.addObject();
        m.put("role", "user");
        m.put("content", "Caller message:\n" + text);
        return b;
    }

    private ObjectNode schema() {
        ObjectNode s = obj();
        ObjectNode p = s.putObject("properties");
        p.set("type", field(enumOf(IncidentType.values())));
        p.set("severity", field(intRange(1, 5)));
        p.set("people", field(intRange(0, 500)));
        p.set("location", field(json.createObjectNode().put("type", "string")));
        p.set("hazards", listOf(enumOf(Hazard.values())));
        p.set("vulnerable", listOf(enumOf(Vulnerable.values())));
        p.putObject("summary").put("type", "string");
        required(s, "type", "severity", "people", "location", "hazards", "vulnerable", "summary");
        return s;
    }

    private ObjectNode field(ObjectNode valueSchema) {
        ObjectNode f = obj();
        ObjectNode p = f.putObject("properties");
        p.set("value", valueSchema);
        p.putObject("confidence").put("type", "number");
        p.putObject("evidence").put("type", "string");
        required(f, "value", "confidence", "evidence");
        return f;
    }

    private ObjectNode listOf(ObjectNode valueSchema) {
        ObjectNode a = json.createObjectNode().put("type", "array");
        a.set("items", field(valueSchema));
        return a;
    }

    private ObjectNode obj() {
        ObjectNode o = json.createObjectNode().put("type", "object");
        o.put("additionalProperties", false);
        return o;
    }

    private void required(ObjectNode o, String... names) {
        ArrayNode r = o.putArray("required");
        for (String n : names) r.add(n);
    }

    private ObjectNode enumOf(Enum<?>[] values) {
        ObjectNode e = json.createObjectNode().put("type", "string");
        ArrayNode a = e.putArray("enum");
        for (Enum<?> v : values) a.add(v.name());
        return e;
    }

    private ObjectNode intRange(int lo, int hi) {
        return json.createObjectNode().put("type", "integer").put("minimum", lo).put("maximum", hi);
    }

    /** Validates the model output and turns evidence quotes into spans of the original text. */
    Extraction parse(String text, JsonNode r) {
        IncidentType type = IncidentType.valueOf(r.path("type").path("value").asText("OTHER"));
        int sev = clamp(r.path("severity").path("value").asInt(3), 1, 5);
        int people = clamp(r.path("people").path("value").asInt(1), 0, 500);
        String loc = r.path("location").path("value").asText("");
        List<Field<Hazard>> hz = new ArrayList<>();
        for (JsonNode h : r.path("hazards")) hz.add(span(text, Hazard.valueOf(h.path("value").asText()), h));
        List<Field<Vulnerable>> vul = new ArrayList<>();
        for (JsonNode v : r.path("vulnerable")) vul.add(span(text, Vulnerable.valueOf(v.path("value").asText()), v));
        String summary = r.path("summary").asText("");
        if (summary.length() > 290) summary = summary.substring(0, 290);
        LanguageInfo lang = languages.detect(text);
        return new Extraction(span(text, type, r.path("type")), span(text, sev, r.path("severity")),
                span(text, people, r.path("people")), hz, vul,
                loc.isBlank() ? Field.inferred(null, 0) : span(text, loc, r.path("location")), summary, lang, name());
    }

    private static <T> Field<T> span(String text, T value, JsonNode f) {
        double conf = Math.max(0, Math.min(1, f.path("confidence").asDouble(0.5)));
        String ev = f.path("evidence").asText("");
        int at = ev.isBlank() ? -1 : text.indexOf(ev);
        if (at < 0 && !ev.isBlank()) at = Text.lower(text).indexOf(Text.lower(ev));
        if (at < 0) return Field.inferred(value, conf * 0.9);   // unverifiable evidence lowers confidence
        return Field.of(value, conf, text.substring(at, at + ev.length()), at, at + ev.length());
    }

    private static int clamp(int v, int lo, int hi) { return Math.max(lo, Math.min(hi, v)); }
}
