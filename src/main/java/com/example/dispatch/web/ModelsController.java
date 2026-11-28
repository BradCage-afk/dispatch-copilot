package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.extraction.RuleBasedExtractor;
import com.example.dispatch.ml.ExtractorEvaluator;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Model comparison on the held-out set: Python training metrics plus a live Java evaluation of every extractor. */
@RestController
@RequestMapping("/api/models")
public class ModelsController {
    private final DispatchSystem sys;
    private volatile Map<String, Object> cached;
    private volatile Map<String, Object> llmResult;

    public ModelsController(DispatchSystem sys) { this.sys = sys; }

    @GetMapping
    public Map<String, Object> models() {
        if (cached == null) {
            List<ExtractorEvaluator.Row> rows = ExtractorEvaluator.heldOut();
            List<Map<String, Object>> evals = new ArrayList<>();
            evals.add(ExtractorEvaluator.evaluate(new RuleBasedExtractor(), rows, sys.geocoder, 80));
            if (sys.mlExtractor != null) {
                evals.add(ExtractorEvaluator.evaluate(new com.example.dispatch.ml.MlExtractor(sys.mlExtractor.model(),
                        com.example.dispatch.ml.MlExtractor.DEFAULT_RULES_OVERRIDE_BELOW, false), rows, sys.geocoder, 80));
                evals.add(ExtractorEvaluator.evaluate(sys.mlExtractor, rows, sys.geocoder, 80));
            }
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("heldOutSize", rows.size());
            m.put("java", evals);
            m.put("training", trainingMetrics());
            m.put("mlRuntime", sys.mlExtractor == null ? "not bundled" : sys.mlExtractor.model().runtime());
            cached = m;
        }
        Map<String, Object> out = new LinkedHashMap<>(cached);
        out.put("llm", llmResult != null ? llmResult : Map.of("status", sys.llmExtractor == null
                ? "not run: ANTHROPIC_API_KEY is not set" : "not run yet: POST /api/models/evaluate-llm (calls the API, costs tokens)"));
        return out;
    }

    /** Runs the LLM extractor on the first {@code limit} held-out messages. Only when a key is configured. */
    @PostMapping("/evaluate-llm")
    public Map<String, Object> evaluateLlm(@RequestParam(defaultValue = "50") int limit) {
        if (sys.llmExtractor == null) throw new ApiException(HttpStatus.BAD_REQUEST, "ANTHROPIC_API_KEY is not set");
        List<ExtractorEvaluator.Row> rows = ExtractorEvaluator.heldOut();
        rows = rows.subList(0, Math.min(Math.max(1, limit), Math.min(200, rows.size())));
        llmResult = ExtractorEvaluator.evaluate(sys.llmExtractor, rows, sys.geocoder, 80);
        return llmResult;
    }

    private Object trainingMetrics() {
        try (InputStream in = getClass().getResourceAsStream("/models/ml_metrics.json")) {
            return in == null ? Map.of() : new ObjectMapper().readValue(in, Map.class);
        } catch (Exception e) {
            return Map.of("error", e.getMessage());
        }
    }
}
