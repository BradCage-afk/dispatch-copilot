package com.example.dispatch.pipeline;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Collects per-stage latencies (microseconds) and reports p50 / p95 / p99. Thread-safe. */
public final class LatencyRecorder {
    private final Map<String, List<Long>> samples = new ConcurrentHashMap<>();

    public void record(String stage, long micros) {
        samples.computeIfAbsent(stage, k -> java.util.Collections.synchronizedList(new ArrayList<>())).add(micros);
    }

    public void clear() { samples.clear(); }

    public Map<String, Map<String, Double>> summary() {
        return summaryOf(List.of("detect", "extract", "geocode", "engine", "total"));
    }

    public Map<String, Map<String, Double>> summaryOf(List<String> stages) {
        Map<String, Map<String, Double>> out = new LinkedHashMap<>();
        for (String stage : stages) {
            List<Long> l = samples.get(stage);
            if (l == null || l.isEmpty()) continue;
            long[] a;
            synchronized (l) { a = l.stream().mapToLong(Long::longValue).toArray(); }
            Arrays.sort(a);
            Map<String, Double> m = new LinkedHashMap<>();
            m.put("count", (double) a.length);
            m.put("p50_ms", pct(a, 0.50) / 1000.0);
            m.put("p95_ms", pct(a, 0.95) / 1000.0);
            m.put("p99_ms", pct(a, 0.99) / 1000.0);
            m.put("max_ms", a[a.length - 1] / 1000.0);
            out.put(stage, m);
        }
        return out;
    }

    static long pct(long[] sorted, double q) {
        int idx = (int) Math.ceil(q * sorted.length) - 1;
        return sorted[Math.max(0, Math.min(sorted.length - 1, idx))];
    }
}
