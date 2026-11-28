package com.example.dispatch.sim;

import com.example.dispatch.domain.Place;
import com.example.dispatch.geo.Gazetteer;
import com.example.dispatch.geo.RoadGraph;
import com.example.dispatch.persistence.BenchmarkRow;
import com.example.dispatch.persistence.Daos;
import com.example.dispatch.persistence.Database;
import com.example.dispatch.persistence.DbConfig;
import com.example.dispatch.persistence.SchemaInitializer;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

/**
 * Command line benchmark: {@code ./benchmark.sh [incidents] [hours] [seed]}. Prints the comparison table and stores
 * every metric in benchmark_results (H2 file database shared with the app through AUTO_SERVER).
 */
public final class BenchmarkMain {
    public static void main(String[] args) throws Exception {
        BenchmarkHarness.Settings d = BenchmarkHarness.Settings.defaults();
        BenchmarkHarness.Settings s = new BenchmarkHarness.Settings(
                args.length > 0 ? Integer.parseInt(args[0]) : d.incidents(),
                args.length > 1 ? Double.parseDouble(args[1]) : d.hours(),
                args.length > 2 ? Long.parseLong(args[2]) : d.seed(), d.surgeSize(), d.tickMs(),
                args.length > 4 ? args[4] : d.fleet());
        int reps = args.length > 3 ? Integer.parseInt(args[3]) : 5;
        List<Place> places = Gazetteer.loadBundled();
        BenchmarkHarness h = new BenchmarkHarness(places, RoadGraph.loadBundled());
        System.out.printf(Locale.ROOT, "Benchmark: %d incidents over %.0f simulated hours, %d replications (seeds %d..%d), "
                + "surge of %d calls each, fleet '%s' (%d units)%n", s.incidents(), s.hours(), reps, s.seed(), s.seed() + reps - 1,
                s.surgeSize(), s.fleet(), Fleet.of(s.fleet(), 0).size());
        System.out.println("Priority mix at call time: " + h.labelMix(s));

        ExecutorService pool = Executors.newFixedThreadPool(Math.min(4, Runtime.getRuntime().availableProcessors()));
        List<BenchmarkHarness.Metrics> results = runAll(h, s, reps, pool);
        pool.shutdown();

        print(results);
        String url = System.getProperty("db.url", "jdbc:h2:file:./data/dispatch;AUTO_SERVER=TRUE");
        try (Database db = new Database(new DbConfig(url, "sa", "", 2))) {
            SchemaInitializer.apply(db);
            String label = save(Daos.jdbc(db), results, s);
            System.out.println("Saved as run '" + label + "' in benchmark_results.");
        } catch (RuntimeException e) {
            System.out.println("Results not saved to the database: " + e.getMessage());
        }
    }

    /** Every variant on every seed; metrics pooled per variant. */
    public static List<BenchmarkHarness.Metrics> runAll(BenchmarkHarness h, BenchmarkHarness.Settings s, int reps,
                                                         ExecutorService pool) throws Exception {
        List<BenchmarkHarness.Metrics> out = new ArrayList<>();
        java.util.Map<BenchmarkHarness.Variant, List<Future<BenchmarkHarness.RunResult>>> fs = new java.util.LinkedHashMap<>();
        for (BenchmarkHarness.Variant v : BenchmarkHarness.DEFAULT_VARIANTS) {
            for (int r = 0; r < reps; r++) {
                BenchmarkHarness.Settings sr = s.withSeed(s.seed() + r);
                fs.computeIfAbsent(v, k -> new ArrayList<>()).add(pool.submit(() -> h.run(v, sr, null)));
            }
        }
        for (var e : fs.entrySet()) {
            List<BenchmarkHarness.RunResult> runs = new ArrayList<>();
            for (Future<BenchmarkHarness.RunResult> f : e.getValue()) runs.add(f.get());
            out.add(BenchmarkHarness.pool(e.getKey(), runs));
        }
        return out;
    }

    static void print(List<BenchmarkHarness.Metrics> rs) {
        String[] rows = {"mean response (min)", "p95 response (min)", "critical mean (min)", "critical p95 (min)",
                "within target (%)", "critical within target (%)", "unit utilization (%)", "unserved", "delayed (>2x target)",
                "preemptions", "served", "wall time (s)"};
        System.out.println("(pooled over all replications: incidents = " + rs.get(0).incidents() + " per variant)");
        StringBuilder sb = new StringBuilder(String.format(Locale.ROOT, "%n%-28s", "metric"));
        for (BenchmarkHarness.Metrics m : rs) sb.append(String.format(Locale.ROOT, "%18s", m.variant()));
        System.out.println(sb);
        for (String r : rows) {
            sb = new StringBuilder(String.format(Locale.ROOT, "%-28s", r));
            for (BenchmarkHarness.Metrics m : rs) sb.append(String.format(Locale.ROOT, "%18s", fmt(value(m, r))));
            System.out.println(sb);
        }
    }

    static String fmt(double v) { return v == Math.rint(v) && Math.abs(v) < 1e7 ? String.valueOf((long) v) : String.format(Locale.ROOT, "%.2f", v); }

    public static double value(BenchmarkHarness.Metrics m, String row) {
        return switch (row) {
            case "mean response (min)" -> m.meanResponseMin();
            case "p95 response (min)" -> m.p95ResponseMin();
            case "critical mean (min)" -> m.meanCriticalMin();
            case "critical p95 (min)" -> m.p95CriticalMin();
            case "within target (%)" -> m.withinTargetPct();
            case "critical within target (%)" -> m.criticalWithinTargetPct();
            case "unit utilization (%)" -> m.utilizationPct();
            case "unserved" -> m.unserved();
            case "delayed (>2x target)" -> m.delayed();
            case "preemptions" -> m.preemptions();
            case "served" -> m.served();
            case "wall time (s)" -> m.runSeconds();
            default -> Double.NaN;
        };
    }

    public static String save(Daos d, List<BenchmarkHarness.Metrics> rs, BenchmarkHarness.Settings s) {
        long now = System.currentTimeMillis();
        String label = "bench-" + s.fleet() + "-" + s.seed() + "-" + s.incidents() + "-" + now;
        List<BenchmarkRow> rows = new ArrayList<>();
        for (BenchmarkHarness.Metrics m : rs) {
            for (String metric : List.of("mean response (min)", "p95 response (min)", "critical mean (min)", "critical p95 (min)",
                    "within target (%)", "critical within target (%)", "unit utilization (%)", "unserved", "delayed (>2x target)",
                    "preemptions", "served", "wall time (s)")) {
                rows.add(new BenchmarkRow(label, m.variant() + "|" + m.strategy(), m.prepositioning(), s.seed(), s.incidents(), metric,
                        value(m, metric), now));
            }
        }
        d.tx().run(c -> d.benchmarks().insertBatch(c, rows));
        return label;
    }
}
