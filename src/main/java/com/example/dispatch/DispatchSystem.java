package com.example.dispatch;

import com.example.dispatch.dispatch.AssignmentStrategy;
import com.example.dispatch.dispatch.CoveragePrepositioner;
import com.example.dispatch.dispatch.DemandModel;
import com.example.dispatch.dispatch.SurgeDetector;
import com.example.dispatch.domain.Assignment;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.extraction.ExtractorSelector;
import com.example.dispatch.extraction.LlmExtractor;
import com.example.dispatch.extraction.RuleBasedExtractor;
import com.example.dispatch.geo.FallbackRoutingService;
import com.example.dispatch.geo.Gazetteer;
import com.example.dispatch.geo.Geocoder;
import com.example.dispatch.geo.GraphRoutingService;
import com.example.dispatch.geo.HaversineRoutingService;
import com.example.dispatch.geo.OsrmRoutingService;
import com.example.dispatch.geo.RoadGraph;
import com.example.dispatch.geo.RoutingService;
import com.example.dispatch.geo.TrafficModel;
import com.example.dispatch.geo.TravelTimeOracle;
import com.example.dispatch.ml.MlExtractor;
import com.example.dispatch.ml.MlModel;
import com.example.dispatch.persistence.Correction;
import com.example.dispatch.persistence.Daos;
import com.example.dispatch.persistence.Database;
import com.example.dispatch.persistence.SchemaInitializer;
import com.example.dispatch.pipeline.LatencyRecorder;
import com.example.dispatch.pipeline.MessagePipeline;
import com.example.dispatch.dispatch.PriorityScorer;
import com.example.dispatch.sim.Fleet;
import com.example.dispatch.sim.IncidentGenerator;
import com.example.dispatch.sim.JdbcDispatchStore;
import com.example.dispatch.sim.ListenerHub;
import com.example.dispatch.sim.SimulationEngine;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Assembles the whole system from plain Java objects (no Spring): database and schema, seed data, gazetteer,
 * routing chain, extractors, engine (restored from the database), pipeline and the 1-second sim ticker.
 */
public final class DispatchSystem implements AutoCloseable {
    public static final Set<String> SITE_KINDS = Set.of("hospital", "fire_station", "police_station", "metro", "junction");

    public final SystemConfig cfg;
    public final Database db;
    public final Daos daos;
    public final Gazetteer gazetteer;
    public final Geocoder geocoder;
    public final RoadGraph graph;
    public final TrafficModel traffic = new TrafficModel();
    public final FallbackRoutingService routing;
    public final TravelTimeOracle oracle;
    public final DemandModel demand;
    public final CoveragePrepositioner prepositioner;
    public final ExtractorSelector extractors;
    public final MlExtractor mlExtractor;
    public final LlmExtractor llmExtractor;
    public final ListenerHub listeners = new ListenerHub();
    public final JdbcDispatchStore store;
    public final SimulationEngine engine;
    public final MessagePipeline pipeline;
    public final LatencyRecorder latency = new LatencyRecorder();
    private ScheduledExecutorService ticker;

    public DispatchSystem(SystemConfig cfg) {
        this.cfg = cfg;
        this.db = new Database(cfg.db());
        SchemaInitializer.apply(db);
        this.daos = Daos.jdbc(db);

        List<Place> places = seedPlaces();
        this.gazetteer = new Gazetteer(places);
        for (Correction k : daos.tx().read(c -> daos.corrections().findLocationCorrections(c))) {
            gazetteer.learn(k.locationPhrase(), k.placeId());
        }
        this.geocoder = new Geocoder(gazetteer);
        this.graph = RoadGraph.loadBundled();
        GraphRoutingService graphRouting = new GraphRoutingService(graph, traffic);
        List<RoutingService> chain = new ArrayList<>();
        if (cfg.routing().equals("auto") && !cfg.osrmUrl().isBlank()) {
            chain.add(new OsrmRoutingService(cfg.osrmUrl(), traffic, cfg.osrmTimeout()));
        }
        chain.add(graphRouting);
        chain.add(new HaversineRoutingService(traffic));
        this.routing = new FallbackRoutingService(chain);
        this.oracle = new TravelTimeOracle(graph, traffic);

        long clock = daos.tx().read(c -> daos.sim().getState(c, "clock")).map(Long::parseLong)
                .orElseGet(this::startTime);
        seedUnits(clock);
        if (cfg.seedHistory()) seedHistory(places, clock);

        this.demand = DemandModel.defaults();
        for (Incident i : daos.tx().read(c -> daos.incidents().findCreatedBetween(c, clock - 14 * 86_400_000L, clock + 86_400_000L))) {
            demand.add(i.point, i.createdAt);
        }
        List<GeoPoint> sites = places.stream().filter(p -> SITE_KINDS.contains(p.kind())).map(Place::point).toList();
        this.prepositioner = new CoveragePrepositioner(demand, sites, oracle, 480);

        MlModel model = MlModel.loadBundled(cfg.useOnnx());
        this.mlExtractor = model == null ? null : new MlExtractor(model);
        this.llmExtractor = cfg.llmApiKey() == null || cfg.llmApiKey().isBlank() ? null
                : new LlmExtractor(cfg.llmApiKey(), cfg.llmModel(), cfg.llmBaseUrl(), cfg.llmTimeout());
        this.extractors = new ExtractorSelector(cfg.extractor(), llmExtractor, mlExtractor, new RuleBasedExtractor());

        this.store = new JdbcDispatchStore(daos);
        this.engine = new SimulationEngine(store, listeners, AssignmentStrategy.byName(cfg.strategy()), routing, oracle,
                cfg.engine(), SurgeDetector.defaults(), prepositioner, clock);
        engine.setSpeed(cfg.speed());
        restore();
        engine.onResolved(i -> demand.add(i.point, i.createdAt));
        this.pipeline = new MessagePipeline(extractors, geocoder, engine, latency,
                key -> daos.tx().read(c -> daos.incidents().findBySourceKey(c, key)).map(i -> i.id));
        if (cfg.ticker()) startTicker();
    }

    private List<Place> seedPlaces() {
        return daos.tx().inTransaction(c -> {
            if (daos.places().count(c) == 0) daos.places().insertBatch(c, Gazetteer.loadBundled());
            return daos.places().findAll(c);
        });
    }

    private void seedUnits(long now) {
        daos.tx().run(c -> {
            // Insert any configured unit that is missing (so switching compact -> city adds units, never removes).
            java.util.Set<String> have = new java.util.HashSet<>();
            for (Unit u : daos.units().findAll(c)) have.add(u.id);
            List<Unit> missing = Fleet.of(cfg.fleet(), now).stream().filter(u -> !have.contains(u.id)).toList();
            if (!missing.isEmpty()) daos.units().insertBatch(c, missing);
        });
    }

    /** First boot only: a week of resolved simulated incidents (batch insert) feeds analytics and the demand model. */
    private void seedHistory(List<Place> places, long now) {
        boolean done = daos.tx().read(c -> daos.sim().getState(c, "history_seeded")).isPresent();
        if (done) return;
        IncidentGenerator gen = new IncidentGenerator(places, 7L);
        PriorityScorer scorer = new PriorityScorer();
        List<Incident> hist = new ArrayList<>();
        java.util.Random rng = new java.util.Random(7L);
        for (IncidentGenerator.Spec s : gen.generate(cfg.historyCount(), now - 7 * 86_400_000L, 7 * 24)) {
            Incident i = s.incident();
            i.createdAt = s.at();
            scorer.apply(i, s.at());
            i.status = IncidentStatus.RESOLVED;
            long resp = (long) ((6 + rng.nextDouble() * 14) * 60_000);
            i.assignedAt = s.at() + 20_000;
            i.firstArrivalAt = s.at() + resp;
            i.resolvedAt = i.firstArrivalAt + (long) ((10 + rng.nextDouble() * 25) * 60_000);
            i.extractor = "history";
            hist.add(i);
        }
        daos.tx().run(c -> {
            daos.incidents().insertBatch(c, hist);
            daos.sim().putState(c, "history_seeded", Integer.toString(hist.size()));
        });
    }

    /** Rebuilds engine state after a restart from units, open incidents and their assignments. */
    private void restore() {
        daos.tx().read(c -> {
            List<Unit> units = daos.units().findAll(c);
            List<Incident> open = daos.incidents().findOpenByPriority(c);
            Map<Long, List<Assignment>> asg = new HashMap<>();
            for (Incident i : open) asg.put(i.id, daos.assignments().findByIncident(c, i.id));
            engine.restore(units, open, asg);
            return null;
        });
    }

    /** Replay reaches back at most 12 simulated hours; older unit snapshots are pruned so the table stays small. */
    public static final long SNAPSHOT_RETENTION_MS = 24 * 3_600_000L;
    private static final int PRUNE_BATCH = 20_000;
    private ScheduledExecutorService housekeeper;

    /**
     * Deletes unit snapshots older than the retention window, in short transactions of at most PRUNE_BATCH rows,
     * outside the engine lock: the simulation keeps running while a large backlog is cleared. Returns rows removed.
     */
    public long pruneSnapshots() {
        long cutoff = engine.now() - SNAPSHOT_RETENTION_MS, total = 0;
        int n;
        do {
            n = daos.tx().inTransaction(c -> daos.snapshots().deleteOlderThan(c, cutoff, PRUNE_BATCH));
            total += n;
        } while (n > 0);
        return total;
    }

    public synchronized void startTicker() {
        if (ticker != null) return;
        if (housekeeper == null) {
            housekeeper = Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "housekeeping");
                t.setDaemon(true);
                return t;
            });
            housekeeper.scheduleWithFixedDelay(() -> {
                try {
                    pruneSnapshots();
                } catch (RuntimeException e) {
                    System.err.println("snapshot pruning failed: " + e);
                }
            }, 5, 60, TimeUnit.SECONDS);
        }
        ticker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "sim-ticker");
            t.setDaemon(true);
            return t;
        });
        ticker.scheduleAtFixedRate(() -> {
            try {
                engine.tick((long) (engine.speed() * 1000));
            } catch (RuntimeException e) {
                System.err.println("tick failed: " + e);
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    public synchronized void stopTicker() {
        if (ticker == null) return;
        ticker.shutdown();
        try {
            if (!ticker.awaitTermination(5, TimeUnit.SECONDS)) ticker.shutdownNow();   // let an in-flight tick finish
        } catch (InterruptedException e) {
            ticker.shutdownNow();
            Thread.currentThread().interrupt();
        }
        ticker = null;
    }

    /**
     * Clears live incidents, puts every unit back at its station, and restarts the clock at the start time and speed
     * (keeps places, the seeded history and benchmark results).
     */
    public void reset() {
        boolean was = ticker != null;
        stopTicker();
        // Hold the engine lock for the whole reset: no tick, report or scenario step can write to the database
        // between the deletes (a snapshot inserted mid-reset used to break the units foreign key).
        synchronized (engine) {
            // TRUNCATE empties the snapshot table in one step. A row-by-row DELETE once ran for hours on millions of
            // rows while holding the engine lock, which froze every request (units vanished from the dashboard).
            daos.tx().run(c -> daos.snapshots().truncate(c));
            daos.tx().run(c -> {
                try (var st = c.createStatement()) {
                    st.executeUpdate("UPDATE units SET incident_id = NULL");
                    st.executeUpdate("DELETE FROM assignments");
                    st.executeUpdate("DELETE FROM incident_events");
                    st.executeUpdate("DELETE FROM priority_factors");
                    st.executeUpdate("DELETE FROM incident_reports");
                    st.executeUpdate("DELETE FROM operator_corrections");
                    st.executeUpdate("DELETE FROM incidents WHERE extractor <> 'history'");
                    st.executeUpdate("DELETE FROM units");
                }
                daos.units().insertBatch(c, Fleet.of(cfg.fleet(), startTime()));
            });
            restore();
            engine.restartClock(startTime(), cfg.speed());   // back to the start time and speed, running
        }
        if (was) startTicker();
    }

    /** Today at the configured start hour (IST): where the simulated clock starts, and where reset returns it. */
    public long startTime() {
        return ZonedDateTime.of(LocalDate.now(TrafficModel.IST).atTime(cfg.startHour(), 0), TrafficModel.IST).toInstant().toEpochMilli();
    }

    @Override
    public void close() {
        stopTicker();
        synchronized (this) { if (housekeeper != null) { housekeeper.shutdownNow(); housekeeper = null; } }
        try { store.saveClock(engine.now()); } catch (RuntimeException ignored) { }
        db.close();
    }
}
