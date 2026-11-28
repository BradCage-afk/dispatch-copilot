package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.persistence.BenchmarkRow;
import com.example.dispatch.sim.BenchmarkHarness;
import com.example.dispatch.sim.BenchmarkMain;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Runs the strategy benchmark in the background. The first replication of the baseline and the optimized strategy
 * streams hourly progress over SSE (benchmark.progress) so the UI can show them side by side; the final pooled table
 * arrives as benchmark.done and is stored in benchmark_results.
 */
@RestController
@RequestMapping("/api/benchmarks")
public class BenchmarkController {
    private final DispatchSystem sys;
    private final SseHub sse;
    private final ExecutorService pool = Executors.newFixedThreadPool(Math.max(2, Math.min(4, Runtime.getRuntime().availableProcessors())), r -> {
        Thread t = new Thread(r, "benchmark");
        t.setDaemon(true);
        return t;
    });
    private final AtomicBoolean running = new AtomicBoolean();

    public BenchmarkController(DispatchSystem sys, SseHub sse) { this.sys = sys; this.sse = sse; }

    public record RunRequest(@Min(20) @Max(2000) Integer incidents, @Min(6) @Max(240) Double hours, Long seed,
                             @Min(1) @Max(10) Integer replications, String fleet) {}

    @PostMapping("/run")
    public Map<String, Object> run(@Valid @RequestBody(required = false) RunRequest req) {
        if (!running.compareAndSet(false, true)) throw new ApiException(HttpStatus.CONFLICT, "a benchmark is already running");
        BenchmarkHarness.Settings d = BenchmarkHarness.Settings.defaults();
        BenchmarkHarness.Settings s = new BenchmarkHarness.Settings(
                req != null && req.incidents() != null ? req.incidents() : d.incidents(),
                req != null && req.hours() != null ? req.hours() : d.hours(),
                req != null && req.seed() != null ? req.seed() : d.seed(), d.surgeSize(), d.tickMs(),
                req != null && req.fleet() != null ? req.fleet() : sys.cfg.fleet());
        com.example.dispatch.sim.Fleet.of(s.fleet(), 0);   // validates the name
        int reps = req != null && req.replications() != null ? req.replications() : 3;
        BenchmarkHarness h = BenchmarkHarness.from(sys);
        Thread.ofPlatform().daemon().name("benchmark-coordinator").start(() -> {
            try {
                List<BenchmarkHarness.Metrics> results = runAll(h, s, reps);
                String label = BenchmarkMain.save(sys.daos, results, s);
                sse.publish("benchmark.done", Map.of("label", label, "results", results, "settings", s, "replications", reps));
            } catch (Exception e) {
                sse.publish("benchmark.failed", Map.of("message", String.valueOf(e.getMessage())));
            } finally {
                running.set(false);
            }
        });
        return Map.of("started", true, "settings", s, "replications", reps, "variants", BenchmarkHarness.DEFAULT_VARIANTS);
    }

    private List<BenchmarkHarness.Metrics> runAll(BenchmarkHarness h, BenchmarkHarness.Settings s, int reps) throws Exception {
        Map<BenchmarkHarness.Variant, List<java.util.concurrent.Future<BenchmarkHarness.RunResult>>> fs = new LinkedHashMap<>();
        for (BenchmarkHarness.Variant v : BenchmarkHarness.DEFAULT_VARIANTS) {
            for (int r = 0; r < reps; r++) {
                BenchmarkHarness.Settings sr = s.withSeed(s.seed() + r);
                boolean live = r == 0 && (v.label().equals("baseline") || v.label().equals("optimized"));
                fs.computeIfAbsent(v, k -> new ArrayList<>()).add(pool.submit(() ->
                        h.run(v, sr, live ? p -> sse.publish("benchmark.progress", p) : null)));
            }
        }
        List<BenchmarkHarness.Metrics> out = new ArrayList<>();
        for (var e : fs.entrySet()) {
            List<BenchmarkHarness.RunResult> runs = new ArrayList<>();
            for (var f : e.getValue()) runs.add(f.get());
            out.add(BenchmarkHarness.pool(e.getKey(), runs));
        }
        return out;
    }

    @GetMapping("/status")
    public Map<String, Object> status() { return Map.of("running", running.get()); }

    @GetMapping
    public List<String> list() { return sys.daos.tx().read(c -> sys.daos.benchmarks().recentLabels(c, 20)); }

    @GetMapping("/latest")
    public Map<String, Object> latest() {
        List<String> labels = list();
        if (labels.isEmpty()) return Map.of();
        return byLabel(labels.get(0));
    }

    /** One stored run as {variant: {metric: value}}. */
    @GetMapping("/{label}")
    public Map<String, Object> byLabel(@PathVariable String label) {
        List<BenchmarkRow> rows = sys.daos.tx().read(c -> sys.daos.benchmarks().findByLabel(c, label));
        if (rows.isEmpty()) throw ApiException.notFound("benchmark " + label);
        Map<String, Map<String, Double>> table = new LinkedHashMap<>();
        for (BenchmarkRow r : rows) table.computeIfAbsent(r.strategy(), k -> new LinkedHashMap<>()).put(r.metric(), r.value());
        return Map.of("label", label, "incidents", rows.get(0).nIncidents(), "seed", rows.get(0).seed(),
                "createdAt", rows.get(0).createdAt(), "table", table);
    }
}
