package com.example.dispatch.sim;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.dispatch.AssignmentStrategy;
import com.example.dispatch.dispatch.CoveragePrepositioner;
import com.example.dispatch.dispatch.DemandModel;
import com.example.dispatch.dispatch.SurgeDetector;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.geo.GraphRoutingService;
import com.example.dispatch.geo.RoadGraph;
import com.example.dispatch.geo.TrafficModel;
import com.example.dispatch.geo.TravelTimeOracle;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Runs the same seeded incident stream through independent simulation instances that differ only in the
 * assignment strategy (and pre-positioning), and measures response times. Everything is deterministic for a seed:
 * offline graph routing, seeded generator, seeded engine.
 */
public final class BenchmarkHarness {
    /** Response-time targets by priority at the time of the call. */
    public static final Map<PriorityLabel, Long> TARGET_MS = Map.of(PriorityLabel.CRITICAL, 8 * 60_000L,
            PriorityLabel.HIGH, 12 * 60_000L, PriorityLabel.MEDIUM, 15 * 60_000L, PriorityLabel.LOW, 20 * 60_000L);

    public record Variant(String label, String strategy, boolean prepositioning) {}

    public static final List<Variant> DEFAULT_VARIANTS = List.of(
            new Variant("baseline", "nearest-free", false),
            new Variant("greedy", "priority-greedy", false),
            new Variant("optimized", "hungarian-batch", false),
            new Variant("optimized+prepos", "hungarian-batch", true));

    public record Settings(int incidents, double hours, long seed, int surgeSize, long tickMs, String fleet) {
        public static Settings defaults() { return new Settings(500, 120, 2026, 30, 10_000, Fleet.METRO); }

        public Settings withSeed(long s) { return new Settings(incidents, hours, s, surgeSize, tickMs, fleet); }
    }

    /** Running or final metrics of one variant. */
    public record Metrics(String variant, String strategy, boolean prepositioning, int incidents, int served,
                          double meanResponseMin, double p95ResponseMin, double meanCriticalMin, double p95CriticalMin,
                          double withinTargetPct, double criticalWithinTargetPct, double utilizationPct, int unserved,
                          int delayed, int preemptions, double runSeconds) {}

    /** Raw samples of one replication, pooled across seeds by {@link #pool}. */
    public record RunResult(Variant variant, long seed, List<Double> responses, List<Double> critical, int within,
                            int critWithin, int critCount, int delayed, int unserved, int total, int preemptions,
                            double busyMs, double unitMs, double seconds) {}

    /** Progress event for the live benchmark view: one per simulated hour per variant. */
    public record Progress(String variant, double hour, double hours, int served, double meanResponseMin,
                           double meanCriticalMin, List<double[]> units) {}

    private final List<Place> places;
    private final RoadGraph graph;
    private final TrafficModel traffic = new TrafficModel();

    public BenchmarkHarness(List<Place> places, RoadGraph graph) {
        this.places = places;
        this.graph = graph;
    }

    public static BenchmarkHarness from(DispatchSystem sys) {
        return new BenchmarkHarness(new ArrayList<>(sys.gazetteer.places()), sys.graph);
    }

    public long startTime() {
        return ZonedDateTime.of(LocalDate.of(2026, 11, 2).atTime(0, 0), TrafficModel.IST).toInstant().toEpochMilli();
    }

    /** The incident stream: N incidents over the horizon with a flood surge around Bellandur on day 2 at 18:00. */
    public List<IncidentGenerator.Spec> scenario(Settings s) {
        IncidentGenerator gen = new IncidentGenerator(places, s.seed());
        long start = startTime();
        int regular = Math.max(0, s.incidents() - s.surgeSize());
        List<IncidentGenerator.Spec> all = new ArrayList<>(gen.generate(regular, start, s.hours()));
        if (s.surgeSize() > 0) {
            long surgeAt = start + (long) (Math.min(s.hours() - 2, 42) * 3_600_000L);
            all.addAll(gen.surge("bellandur", s.surgeSize(), surgeAt, 40 * 60_000L, 900));
        }
        all.sort((a, b) -> Long.compare(a.at(), b.at()));
        return all;
    }

    /** Demand history for pre-positioning: a separate seed, so the model never sees the test incidents. */
    DemandModel trainDemand(Settings s) {
        DemandModel d = DemandModel.defaults();
        IncidentGenerator hist = new IncidentGenerator(places, s.seed() + 7919);
        long start = startTime() - 14 * 86_400_000L;
        for (IncidentGenerator.Spec sp : hist.generate(2000, start, 14 * 24)) d.add(sp.incident().point, sp.at());
        return d;
    }

    public RunResult run(Variant v, Settings s, Consumer<Progress> progress) {
        long wall = System.nanoTime();
        List<IncidentGenerator.Spec> specs = scenario(s);
        TravelTimeOracle oracle = new TravelTimeOracle(graph, traffic);
        CoveragePrepositioner prepos = null;
        if (v.prepositioning()) {
            List<GeoPoint> sites = places.stream().filter(p -> DispatchSystem.SITE_KINDS.contains(p.kind())).map(Place::point).toList();
            prepos = new CoveragePrepositioner(trainDemand(s), sites, oracle, 480);
        }
        EngineConfig cfg = new EngineConfig(true, true, 25, 300, -1 /* no dedup: every generated call is distinct */,
                v.prepositioning(), 30 * 60_000L, true, 3, 5 * 60_000L, Long.MAX_VALUE, s.seed());
        InMemoryDispatchStore store = new InMemoryDispatchStore();
        Map<Long, PriorityLabel> initialLabel = new HashMap<>();
        EngineListener collect = new EngineListener() {
            @Override public void incidentCreated(Incident i) { initialLabel.put(i.id, i.priorityLabel); }
        };
        long start = startTime();
        SimulationEngine e = new SimulationEngine(store, collect, AssignmentStrategy.byName(v.strategy()),
                new GraphRoutingService(graph, traffic), oracle, cfg, SurgeDetector.defaults(), prepos, start);
        e.addUnits(Fleet.of(s.fleet(), start));

        long end = start + (long) (s.hours() * 3_600_000L);
        long drainUntil = end + 6 * 3_600_000L;
        int next = 0;
        double busyMs = 0, totalUnitMs = 0;
        Map<String, double[]> byType = new java.util.TreeMap<>();
        long nextProgress = start + 3_600_000L;
        while (e.now() < drainUntil) {
            while (next < specs.size() && specs.get(next).at() <= e.now()) {
                e.submit(specs.get(next).incident().copy(), "benchmark");
                next++;
            }
            e.tick(s.tickMs());
            if (e.now() <= end) {
                for (Unit u : e.units()) {
                    if (u.mutualAid) continue;
                    totalUnitMs += s.tickMs();
                    double[] bt = byType.computeIfAbsent(u.type.name(), k -> new double[2]);
                    bt[1] += s.tickMs();
                    if (u.status != UnitStatus.AVAILABLE) { busyMs += s.tickMs(); bt[0] += s.tickMs(); }
                }
            }
            if (progress != null && e.now() >= nextProgress && e.now() <= end) {
                Metrics m = pool(v, List.of(result(v, s.seed(), store, initialLabel, busyMs, totalUnitMs, wall, specs.size())));
                List<double[]> pos = e.units().stream().map(u -> new double[]{u.position.lat(), u.position.lon(),
                        u.status == UnitStatus.AVAILABLE ? 0 : 1}).toList();
                progress.accept(new Progress(v.label(), (e.now() - start) / 3_600_000.0, s.hours(), m.served(),
                        m.meanResponseMin(), m.meanCriticalMin(), pos));
                nextProgress += 3_600_000L;
            }
            if (next >= specs.size() && e.openIncidents().isEmpty() && e.now() > end) break;
        }
        if (Boolean.getBoolean("bench.debug")) {
            StringBuilder sb = new StringBuilder(v.label() + " utilization by type:");
            byType.forEach((k, a) -> sb.append(String.format(" %s=%.0f%%", k, 100 * a[0] / a[1])));
            System.out.println(sb);
        }
        return result(v, s.seed(), store, initialLabel, busyMs, totalUnitMs, wall, specs.size());
    }

    private RunResult result(Variant v, long seed, InMemoryDispatchStore store, Map<Long, PriorityLabel> label, double busyMs,
                             double totalUnitMs, long wall, int total) {
        List<Incident> all = store.incidents();
        List<Double> resp = new ArrayList<>(), crit = new ArrayList<>();
        int within = 0, critWithin = 0, critCount = 0, delayed = 0, unserved = 0;
        for (Incident i : all) {
            PriorityLabel l = label.getOrDefault(i.id, PriorityLabel.LOW);
            if (l == PriorityLabel.CRITICAL) critCount++;
            if (i.firstArrivalAt == null) { unserved++; continue; }   // never reached by the end of the drain period
            long r = i.firstArrivalAt - i.createdAt;
            resp.add(r / 60_000.0);
            if (r <= TARGET_MS.get(l)) within++;
            if (r > 2 * TARGET_MS.get(l)) delayed++;
            if (l == PriorityLabel.CRITICAL) {
                crit.add(r / 60_000.0);
                if (r <= TARGET_MS.get(l)) critWithin++;
            }
        }
        return new RunResult(v, seed, resp, crit, within, critWithin, critCount, delayed, unserved, total,
                store.preemptions(), busyMs, totalUnitMs, (System.nanoTime() - wall) / 1e9);
    }

    /** Metrics over all replications of a variant, computed from the pooled samples. */
    public static Metrics pool(Variant v, List<RunResult> runs) {
        List<Double> resp = new ArrayList<>(), crit = new ArrayList<>();
        int within = 0, critWithin = 0, critCount = 0, delayed = 0, unserved = 0, total = 0, pre = 0;
        double busy = 0, unitMs = 0, secs = 0;
        for (RunResult r : runs) {
            resp.addAll(r.responses()); crit.addAll(r.critical());
            within += r.within(); critWithin += r.critWithin(); critCount += r.critCount(); delayed += r.delayed();
            unserved += r.unserved(); total += r.total(); pre += r.preemptions(); busy += r.busyMs(); unitMs += r.unitMs();
            secs += r.seconds();
        }
        int n = Math.max(1, total);
        return new Metrics(v.label(), v.strategy(), v.prepositioning(), total, resp.size(), round(mean(resp)), round(pct(resp, 0.95)),
                round(mean(crit)), round(pct(crit, 0.95)), round(100.0 * within / n), round(100.0 * critWithin / Math.max(1, critCount)),
                round(unitMs == 0 ? 0 : 100.0 * busy / unitMs), unserved, delayed, pre, round(secs));
    }

    static double mean(List<Double> xs) { return xs.isEmpty() ? 0 : xs.stream().mapToDouble(Double::doubleValue).average().orElse(0); }

    static double pct(List<Double> xs, double q) {
        if (xs.isEmpty()) return 0;
        double[] a = xs.stream().mapToDouble(Double::doubleValue).toArray();
        Arrays.sort(a);
        return a[Math.max(0, Math.min(a.length - 1, (int) Math.ceil(q * a.length) - 1))];
    }

    static double round(double v) { return Math.round(v * 100) / 100.0; }

    /** Counts by initial priority label: shows the mix the benchmark is run on. */
    public Map<String, Integer> labelMix(Settings s) {
        Map<PriorityLabel, Integer> m = new EnumMap<>(PriorityLabel.class);
        com.example.dispatch.dispatch.PriorityScorer sc = new com.example.dispatch.dispatch.PriorityScorer();
        for (IncidentGenerator.Spec sp : scenario(s)) {
            Incident i = sp.incident().copy();
            i.createdAt = sp.at();
            m.merge(sc.score(i, sp.at()).label(), 1, Integer::sum);
        }
        Map<String, Integer> out = new LinkedHashMap<>();
        m.forEach((k, v) -> out.put(k.name(), v));
        return out;
    }
}
