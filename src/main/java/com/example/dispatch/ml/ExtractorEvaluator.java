package com.example.dispatch.ml;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.extraction.Extractor;
import com.example.dispatch.geo.Geocoder;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Scores extractors on the bundled held-out test set with the same metrics as the Python training script:
 * type accuracy and macro-F1, severity accuracy, macro-F1 and within-one-level accuracy, confusion matrices,
 * per-language type accuracy, plus location top-1 through the geocoder.
 */
public final class ExtractorEvaluator {
    static final List<String> TYPES = List.of("FIRE", "MEDICAL", "ACCIDENT", "CRIME", "RESCUE", "OTHER");

    public record Row(String text, String type, int severity, String lang, String place) {}

    public static List<Row> heldOut() {
        try (InputStream in = ExtractorEvaluator.class.getResourceAsStream("/models/heldout_test.jsonl")) {
            if (in == null) return List.of();
            ObjectMapper om = new ObjectMapper();
            List<Row> rows = new ArrayList<>();
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank()) continue;
                JsonNode n = om.readTree(line);
                rows.add(new Row(n.get("text").asText(), n.get("type").asText(), n.get("severity").asInt(),
                        n.get("lang").asText(), n.get("place").isNull() ? null : n.get("place").asText()));
            }
            return rows;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    public static Map<String, Object> evaluate(Extractor ex, List<Row> rows, Geocoder geocoder, int keepPredictions) {
        long t0 = System.nanoTime();
        int[][] cmT = new int[6][6], cmS = new int[5][5];
        int okT = 0, okS = 0, within = 0, locN = 0, locOk = 0, errors = 0;
        Map<String, int[]> byLang = new TreeMap<>();
        List<Map<String, Object>> preds = new ArrayList<>();
        for (Row r : rows) {
            Extraction e;
            try {
                e = ex.extract(r.text());
            } catch (RuntimeException err) {
                errors++;
                continue;
            }
            String t = e.type().value().name();
            int s = e.severity().value();
            cmT[TYPES.indexOf(r.type())][TYPES.indexOf(t)]++;
            cmS[r.severity() - 1][s - 1]++;
            if (t.equals(r.type())) okT++;
            if (s == r.severity()) okS++;
            if (Math.abs(s - r.severity()) <= 1) within++;
            int[] l = byLang.computeIfAbsent(r.lang(), k -> new int[2]);
            l[1]++;
            if (t.equals(r.type())) l[0]++;
            String place = null;
            if (r.place() != null && geocoder != null) {
                locN++;
                place = geocoder.resolve(e.location().value(), r.text()).placeId();
                if (r.place().equals(place)) locOk++;
            }
            if (preds.size() < keepPredictions) {
                Map<String, Object> p = new LinkedHashMap<>();
                p.put("text", r.text());
                p.put("lang", r.lang());
                p.put("type", r.type());
                p.put("predType", t);
                p.put("typeConf", round(e.type().confidence()));
                p.put("severity", r.severity());
                p.put("predSeverity", s);
                p.put("sevConf", round(e.severity().confidence()));
                p.put("place", r.place());
                p.put("predPlace", place);
                preds.add(p);
            }
        }
        int n = Math.max(1, rows.size() - errors);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("extractor", ex.name());
        m.put("n", n);
        m.put("errors", errors);
        m.put("type_accuracy", round(okT / (double) n));
        m.put("type_macro_f1", round(macroF1(cmT)));
        m.put("severity_accuracy", round(okS / (double) n));
        m.put("severity_macro_f1", round(macroF1(cmS)));
        m.put("severity_within_one", round(within / (double) n));
        m.put("location_top1", locN == 0 ? null : round(locOk / (double) locN));
        Map<String, Double> lang = new LinkedHashMap<>();
        byLang.forEach((k, v) -> lang.put(k, round(v[0] / (double) v[1])));
        m.put("type_accuracy_by_language", lang);
        m.put("type_confusion", Map.of("labels", TYPES, "matrix", cmT));
        m.put("severity_confusion", Map.of("labels", List.of(1, 2, 3, 4, 5), "matrix", cmS));
        m.put("ms_per_message", round((System.nanoTime() - t0) / 1e6 / Math.max(1, rows.size())));
        m.put("predictions", preds);
        return m;
    }

    static double macroF1(int[][] cm) {
        double sum = 0;
        int k = cm.length;
        for (int c = 0; c < k; c++) {
            int tp = cm[c][c], fp = 0, fn = 0;
            for (int o = 0; o < k; o++) { if (o != c) { fp += cm[o][c]; fn += cm[c][o]; } }
            double p = tp + fp == 0 ? 0 : tp / (double) (tp + fp), r = tp + fn == 0 ? 0 : tp / (double) (tp + fn);
            sum += p + r == 0 ? 0 : 2 * p * r / (p + r);
        }
        return sum / k;
    }

    static double round(double v) { return Math.round(v * 10000) / 10000.0; }
}
