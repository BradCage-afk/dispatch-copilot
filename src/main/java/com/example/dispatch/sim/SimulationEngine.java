package com.example.dispatch.sim;

import com.example.dispatch.dispatch.AssignmentStrategy;
import com.example.dispatch.dispatch.EtaFunction;
import com.example.dispatch.dispatch.Deduplicator;
import com.example.dispatch.dispatch.Need;
import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.dispatch.Prepositioner;
import com.example.dispatch.dispatch.PriorityScorer;
import com.example.dispatch.dispatch.SurgeDetector;
import com.example.dispatch.dispatch.UnitRequirements;
import com.example.dispatch.domain.Assignment;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.domain.UnitType;
import com.example.dispatch.geo.Route;
import com.example.dispatch.geo.RoutingService;
import com.example.dispatch.geo.TravelTimeOracle;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Discrete-time dispatch simulation. Owns units, open incidents and unit movement; every state change goes through
 * {@link DispatchStore} and is announced to the {@link EngineListener}. All public methods are synchronized, so the
 * engine is a single serialized state machine; the JDBC store adds row locks underneath as a second guard.
 *
 * Unit lifecycle: AVAILABLE -> EN_ROUTE -> ON_SCENE -> RETURNING -> AVAILABLE.
 * Incident lifecycle: NEW -> ASSIGNED -> UNITS_EN_ROUTE -> ON_SCENE -> RESOLVED.
 */
public final class SimulationEngine {

    public enum Purpose { TO_SCENE, RETURN, REPOSITION }

    /** An incident must score at least this much to take a unit from another (plus the configured margin). */
    static final double PREEMPT_MIN_SCORE = 60;

    record Leg(Route route, long startAt, long durationMs, Long incidentId, Purpose purpose) {
        double fraction(long now) { return durationMs <= 0 ? 1 : (now - startAt) / (double) durationMs; }
        long arriveAt() { return startAt + durationMs; }
    }

    public record State(long now, double speed, boolean paused, String trafficLabel, int openIncidents,
                        int unitsAvailable, int unitsTotal, boolean surgeMode) {}

    public record SubmitResult(Incident incident, boolean duplicate) {}

    private final DispatchStore store;
    private final EngineListener listener;
    private AssignmentStrategy strategy;
    private final RoutingService routing;
    private final TravelTimeOracle oracle;
    private final PriorityScorer scorer = new PriorityScorer();
    private final EngineConfig cfg;
    private final Deduplicator dedup;
    private final SurgeDetector surge;
    private final Prepositioner prepositioner;
    private final Random rng;

    private long now;
    private double speed = 20;
    private boolean paused;
    private final Map<String, Unit> units = new LinkedHashMap<>();
    private final Map<Long, Incident> open = new LinkedHashMap<>();
    private final Map<Long, List<UnitType>> required = new HashMap<>();
    private final Map<Long, Set<String>> assigned = new HashMap<>();
    private final Map<Long, List<UnitType>> served = new HashMap<>();
    private final Map<String, Leg> legs = new HashMap<>();
    private final Map<String, Long> sceneUntil = new HashMap<>();
    private final Map<Long, List<Pick>> recommendations = new HashMap<>();
    private final List<Unit> pendingMutualAid = new ArrayList<>();
    private final Map<Unit, Long> mutualAidAt = new HashMap<>();
    private final List<Consumer<Incident>> resolvedHooks = new ArrayList<>();
    private SurgeCluster activeSurge;
    private long lastRescore, lastSnapshot, lastReposition, lastClockSave, lastStateEvent;
    private int mutualAidSeq;

    public SimulationEngine(DispatchStore store, EngineListener listener, AssignmentStrategy strategy,
                            RoutingService routing, TravelTimeOracle oracle, EngineConfig cfg,
                            SurgeDetector surge, Prepositioner prepositioner, long startTime) {
        this.store = store;
        this.listener = listener;
        this.strategy = strategy;
        this.routing = routing;
        this.oracle = oracle;
        this.cfg = cfg;
        this.dedup = new Deduplicator(cfg.dedupRadiusM(), cfg.dedupWindowMs());
        this.surge = surge;
        this.prepositioner = prepositioner;
        this.rng = new Random(cfg.seed());
        this.now = startTime;
        this.lastRescore = startTime;
        this.lastSnapshot = startTime;
        this.lastReposition = startTime - cfg.repositionEveryMs();   // reposition on the first tick
    }

    // ------------------------------------------------------------------ setup and restore

    public synchronized void addUnits(Collection<Unit> us) {
        for (Unit u : us) units.put(u.id, u);
    }

    /** Rebuilds in-memory state from persisted units, open incidents and their assignments. */
    public synchronized void restore(Collection<Unit> us, Collection<Incident> incidents, Map<Long, List<Assignment>> asg) {
        units.clear();
        open.clear();
        required.clear();
        assigned.clear();
        served.clear();
        legs.clear();
        sceneUntil.clear();
        recommendations.clear();
        pendingMutualAid.clear();
        mutualAidAt.clear();
        activeSurge = null;
        for (Unit u : us) units.put(u.id, u);
        for (Incident i : incidents) {
            open.put(i.id, i);
            required.put(i.id, new ArrayList<>(UnitRequirements.of(i, fleetTypes())));
            Set<String> act = new HashSet<>();
            List<UnitType> done = new ArrayList<>();
            for (Assignment a : asg.getOrDefault(i.id, List.of())) {
                Unit u = units.get(a.unitId());
                if (u == null) continue;
                if (a.status().equals("ACTIVE") || a.status().equals("ARRIVED")) act.add(u.id);
                else if (a.status().equals("COMPLETED")) done.add(u.type);
            }
            assigned.put(i.id, act);
            served.put(i.id, done);
        }
        for (Unit u : units.values()) {
            switch (u.status) {
                case EN_ROUTE -> {
                    Incident i = u.incidentId == null ? null : open.get(u.incidentId);
                    if (i == null) sendHome(u); else startLeg(u, i.point, i.id, Purpose.TO_SCENE);
                }
                case ON_SCENE -> {
                    Incident i = u.incidentId == null ? null : open.get(u.incidentId);
                    if (i == null) sendHome(u); else sceneUntil.put(u.id, now + serviceMs(i) / 2);
                }
                case RETURNING -> sendHome(u);
                default -> { }
            }
        }
    }

    public synchronized void onResolved(Consumer<Incident> hook) { resolvedHooks.add(hook); }

    // ------------------------------------------------------------------ incoming incidents

    /**
     * Adds a scored, geocoded incident. A compatible open incident nearby within the window absorbs it as an extra
     * report instead (dedup); in surge mode the dedup radius doubles.
     */
    public synchronized SubmitResult submit(Incident draft, String reportText) {
        draft.createdAt = now;
        double radiusBoost = activeSurge != null ? 2 : 1;
        Optional<Incident> dup = new Deduplicator(dedup.radiusM() * radiusBoost, cfg.dedupWindowMs())
                .findDuplicate(draft.type, draft.point, draft.uncertaintyM, now, open.values());
        if (dup.isPresent()) {
            Incident i = dup.get();
            merge(i, draft);
            scorer.apply(i, now);
            store.linkReport(i, reportText, draft.language, draft.point.lat(), draft.point.lon(), now);
            requirementsChanged(i);
            listener.incidentUpdated(i);
            dispatch();
            return new SubmitResult(i, true);
        }
        scorer.apply(draft, now);
        store.createIncident(draft, reportText, now);
        open.put(draft.id, draft);
        required.put(draft.id, new ArrayList<>(UnitRequirements.of(draft, fleetTypes())));
        assigned.put(draft.id, new HashSet<>());
        served.put(draft.id, new ArrayList<>());
        listener.incidentCreated(draft);
        detectSurge();
        dispatch();
        return new SubmitResult(draft, false);
    }

    private static void merge(Incident i, Incident d) {
        i.reportCount++;
        i.severity = Math.max(i.severity, d.severity);
        i.people = Math.max(i.people, d.people);
        i.hazards.addAll(d.hazards);
        i.vulnerable.addAll(d.vulnerable);
        i.extractionConfidence = Math.min(1, Math.max(i.extractionConfidence, d.extractionConfidence) + 0.05);
        if (d.locConfidence > i.locConfidence) {
            i.point = Deduplicator.mergePoint(i, d.point, d.locConfidence);
            i.locConfidence = Math.min(0.97, d.locConfidence + 0.03);
            i.locationName = d.locationName;
            i.placeId = d.placeId;
            i.uncertaintyM = Math.min(i.uncertaintyM, d.uncertaintyM);
        } else {
            i.locConfidence = Math.min(0.97, i.locConfidence + 0.03);
        }
        if (i.type == IncidentType.OTHER && d.type != IncidentType.OTHER) i.type = d.type;
    }

    private void requirementsChanged(Incident i) {
        List<UnitType> need = new ArrayList<>(UnitRequirements.of(i, fleetTypes()));
        List<UnitType> old = required.get(i.id);
        // Never shrink below what is already committed.
        if (old != null && old.size() > need.size()) return;
        required.put(i.id, need);
    }

    // ------------------------------------------------------------------ operator actions

    public synchronized Optional<Incident> applyCorrection(long id, IncidentType type, Integer severity, GeoPoint point,
                                                          String placeId, String locationName) {
        Incident i = open.get(id);
        if (i == null) return Optional.empty();
        if (type != null) i.type = type;
        if (severity != null) i.severity = Math.max(1, Math.min(5, severity));
        if (point != null) {
            i.point = point;
            i.locConfidence = 0.99;
            i.uncertaintyM = 30;
            i.placeId = placeId;
            if (locationName != null) i.locationName = locationName;
            for (String uid : assigned.getOrDefault(id, Set.of())) {
                Unit u = units.get(uid);
                if (u.status == UnitStatus.EN_ROUTE) startLeg(u, point, id, Purpose.TO_SCENE);
            }
        }
        scorer.apply(i, now);
        requirementsChanged(i);
        store.updateIncident(i, "CORRECTED", "operator correction", now);
        listener.incidentUpdated(i);
        dispatch();
        return Optional.of(i);
    }

    /** Operator approves the recommended units (used when auto-approve is off). */
    public synchronized boolean approve(long id) {
        Incident i = open.get(id);
        List<Pick> picks = recommendations.remove(id);
        if (i == null || picks == null || picks.isEmpty()) return false;
        List<Pick> stillFree = picks.stream().filter(p -> isFree(units.get(p.unitId()))).toList();
        boolean ok = commit(i, stillFree);
        dispatch();
        return ok;
    }

    public synchronized Map<Long, List<Pick>> recommendations() { return Map.copyOf(recommendations); }

    public synchronized Optional<Incident> resolve(long id, String detail) {
        Incident i = open.get(id);
        if (i == null) return Optional.empty();
        List<Unit> released = new ArrayList<>();
        for (String uid : new ArrayList<>(assigned.getOrDefault(id, Set.of()))) {
            Unit u = units.get(uid);
            sceneUntil.remove(uid);
            released.add(u);
        }
        finishIncident(i, released, detail);
        return Optional.of(i);
    }

    // ------------------------------------------------------------------ the tick

    /** Advances simulated time by {@code dtMs} (ignored while paused). */
    public synchronized void tick(long dtMs) {
        if (paused) return;
        now += dtMs;
        List<Unit> moved = moveUnits();
        completeSceneWork();
        releaseMutualAid();
        if (now - lastRescore >= 30_000) { rescore(); lastRescore = now; }
        dispatch();
        if (prepositioner != null && cfg.prepositioning() && now - lastReposition >= cfg.repositionEveryMs()) {
            reposition();
            lastReposition = now;
        }
        if (activeSurge != null && activeSurge.incidentIds().stream().noneMatch(open::containsKey)) {
            listener.surgeEnded(activeSurge.id());
            activeSurge = null;
        }
        if (activeSurge == null) releaseIdleMutualAid();
        if (!moved.isEmpty()) { store.positions(moved, now); listener.unitsMoved(moved); }
        if (now - lastSnapshot >= cfg.snapshotEveryMs()) { store.snapshot(units.values(), now); lastSnapshot = now; }
        if (now - lastClockSave >= 60_000) { store.saveClock(now); lastClockSave = now; }
        if (now - lastStateEvent >= 5_000) { listener.simState(state()); lastStateEvent = now; }
    }

    private List<Unit> moveUnits() {
        List<Unit> moved = new ArrayList<>();
        for (Unit u : units.values()) {
            Leg leg = legs.get(u.id);
            if (leg == null) continue;
            double f = leg.fraction(now);
            u.position = leg.route().pointAt(Math.min(1, f));
            u.updatedAt = now;
            moved.add(u);
            if (f >= 1) arrive(u, leg);
        }
        // UNITS_EN_ROUTE once the first claimed unit is actually moving
        for (Incident i : open.values()) {
            if (i.status == IncidentStatus.ASSIGNED && assigned.get(i.id).stream()
                    .anyMatch(id -> units.get(id).status == UnitStatus.EN_ROUTE)) {
                i.status = IncidentStatus.UNITS_EN_ROUTE;
                store.updateIncident(i, "UNITS_EN_ROUTE", "units moving", now);
                listener.incidentUpdated(i);
            }
        }
        return moved;
    }

    private void arrive(Unit u, Leg leg) {
        legs.remove(u.id);
        switch (leg.purpose()) {
            case TO_SCENE -> {
                Incident i = open.get(leg.incidentId());
                if (i == null) { sendHome(u); return; }
                setStatus(u, UnitStatus.ON_SCENE);
                sceneUntil.put(u.id, now + serviceMs(i));
                if (i.firstArrivalAt == null) i.firstArrivalAt = now;
                i.status = IncidentStatus.ON_SCENE;
                scorer.apply(i, now);
                store.unitArrived(u, i, now);
                listener.unitUpdated(u, null);
                listener.incidentUpdated(i);
            }
            case RETURN -> {
                setStatus(u, UnitStatus.AVAILABLE);
                u.incidentId = null;
                store.unitUpdated(u, now);
                listener.unitUpdated(u, null);
            }
            case REPOSITION -> {
                store.unitUpdated(u, now);
                listener.unitUpdated(u, null);
            }
        }
    }

    private void completeSceneWork() {
        for (Map.Entry<String, Long> e : new ArrayList<>(sceneUntil.entrySet())) {
            if (e.getValue() > now) continue;
            sceneUntil.remove(e.getKey());
            Unit u = units.get(e.getKey());
            Incident i = u.incidentId == null ? null : open.get(u.incidentId);
            if (i == null) { sendHome(u); continue; }
            assigned.get(i.id).remove(u.id);
            served.get(i.id).add(u.type);
            store.unitCleared(u, i, now);
            sendHome(u);
            if (pending(i).isEmpty() && assigned.get(i.id).isEmpty()) finishIncident(i, List.of(), "all units cleared");
        }
    }

    private void finishIncident(Incident i, Collection<Unit> released, String detail) {
        i.status = IncidentStatus.RESOLVED;
        i.resolvedAt = now;
        for (Unit u : released) assigned.get(i.id).remove(u.id);
        store.incidentResolved(i, released, detail, now);
        for (Unit u : released) {
            if (u.status == UnitStatus.EN_ROUTE || u.status == UnitStatus.ON_SCENE) sendHome(u);
        }
        open.remove(i.id);
        required.remove(i.id);
        assigned.remove(i.id);
        served.remove(i.id);
        recommendations.remove(i.id);
        listener.incidentUpdated(i);
        for (Consumer<Incident> h : resolvedHooks) h.accept(i);
    }

    private void sendHome(Unit u) {
        sceneUntil.remove(u.id);
        if (u.position.distanceTo(u.base()) < 50) {
            legs.remove(u.id);
            setStatus(u, UnitStatus.AVAILABLE);
            u.incidentId = null;
            store.unitUpdated(u, now);
            listener.unitUpdated(u, null);
            return;
        }
        setStatus(u, UnitStatus.RETURNING);
        Route r = startLeg(u, u.base(), u.incidentId, Purpose.RETURN);
        store.unitUpdated(u, now);
        listener.unitUpdated(u, r);
    }

    /** Unit types present in the fleet right now (requirements adapt to it). */
    private java.util.Set<UnitType> fleetTypes() {
        java.util.Set<UnitType> t = java.util.EnumSet.noneOf(UnitType.class);
        for (Unit u : units.values()) t.add(u.type);
        return t;
    }

    private boolean rushHour(long t) { return new com.example.dispatch.geo.TrafficModel().multiplier(t) >= 1.5; }

    /** A road route with the travel time scaled for the unit type (bike ambulances are faster in traffic). */
    private Route routeFor(Unit u, GeoPoint dest, long t) {
        Route r = routing.route(u.position, dest, t);
        double f = u.type.travelFactor(rushHour(t));
        return f == 1.0 ? r : new Route(r.polyline(), r.distanceM(), r.etaS() * f, r.source());
    }

    private double etaFor(Unit u, GeoPoint dest) {
        return oracle.etaSeconds(u.position, dest, now) * u.type.travelFactor(rushHour(now));
    }

    private Route startLeg(Unit u, GeoPoint dest, Long incidentId, Purpose purpose) {
        Route r = routeFor(u, dest, now);
        legs.put(u.id, new Leg(r, now, Math.max(1000, (long) (r.etaS() * 1000)), incidentId, purpose));
        return r;
    }

    private void setStatus(Unit u, UnitStatus s) {
        if (u.status != s) { u.status = s; u.statusSince = now; }
    }

    private long serviceMs(Incident i) {
        double base = switch (i.type) {
            case FIRE -> 25; case MEDICAL -> 12; case ACCIDENT, CRIME -> 15; case RESCUE -> 30; case OTHER -> 10;
        };
        double mins = base * (0.7 + 0.15 * i.severity) * (0.8 + 0.4 * rng.nextDouble());
        return (long) (mins * 60_000);
    }

    private void rescore() {
        for (Incident i : open.values()) {
            double before = i.priorityScore;
            PriorityLabel lb = i.priorityLabel;
            scorer.apply(i, now);
            if (Math.abs(i.priorityScore - before) >= 0.5 || lb != i.priorityLabel) {
                store.updateIncident(i, null, null, now);
                listener.incidentUpdated(i);
            }
        }
    }

    // ------------------------------------------------------------------ dispatch

    /** Unit types still needed by an incident (required minus committed minus already served). */
    List<UnitType> pending(Incident i) {
        Map<UnitType, Integer> have = new EnumMap<>(UnitType.class);
        for (String id : assigned.getOrDefault(i.id, Set.of())) have.merge(units.get(id).type, 1, Integer::sum);
        for (UnitType t : served.getOrDefault(i.id, List.of())) have.merge(t, 1, Integer::sum);
        List<UnitType> out = new ArrayList<>();
        for (UnitType t : required.getOrDefault(i.id, List.of())) {
            int h = have.getOrDefault(t, 0);
            if (h > 0) have.put(t, h - 1); else out.add(t);
        }
        return out;
    }

    private boolean isFree(Unit u) {
        return u != null && u.status.dispatchable() && !mutualAidAt.containsKey(u)
                && (legs.get(u.id) == null || legs.get(u.id).purpose() != Purpose.TO_SCENE);
    }

    private void dispatch() {
        List<Need> needs = new ArrayList<>();
        for (Incident i : open.values()) {
            if (!cfg.autoApprove() && recommendations.containsKey(i.id)) continue;
            double p = i.priorityScore;
            if (activeSurge != null) p += 5 * Math.min(10, i.people) + 3 * i.severity;   // surge: lives at risk first
            for (UnitType t : pending(i)) needs.add(new Need(i.id, t, p, i.createdAt, i.point, now - i.createdAt));
        }
        if (needs.isEmpty()) return;
        List<Unit> free = units.values().stream().filter(this::isFree).toList();
        if (!free.isEmpty()) {
            EtaFunction eta = new EtaFunction() {
                @Override public double etaSeconds(GeoPoint a, GeoPoint b) { return oracle.etaSeconds(a, b, now); }
                @Override public double etaFor(Unit u, GeoPoint to) { return SimulationEngine.this.etaFor(u, to); }
            };
            List<Pick> picks = strategy.assign(needs, free, eta);
            Map<Long, List<Pick>> byIncident = new LinkedHashMap<>();
            for (Pick p : picks) byIncident.computeIfAbsent(p.incidentId(), k -> new ArrayList<>()).add(p);
            for (Map.Entry<Long, List<Pick>> e : byIncident.entrySet()) {
                Incident i = open.get(e.getKey());
                if (cfg.autoApprove()) commit(i, e.getValue());
                else { recommendations.put(i.id, e.getValue()); listener.incidentUpdated(i); }
            }
        }
        if (cfg.preemption()) preemptForCritical();
    }

    private boolean commit(Incident i, List<Pick> picks) {
        if (picks.isEmpty()) return false;
        // Route all picked units concurrently: an HTTP routing backend would otherwise add its latency per unit.
        Map<String, Route> routes = new java.util.concurrent.ConcurrentHashMap<>();
        GeoPoint dest = i.point;
        long t = now;
        picks.parallelStream().forEach(p -> routes.put(p.unitId(), routeFor(units.get(p.unitId()), dest, t)));
        if (!store.claim(i, picks, routes, strategy.name(), now)) return false;
        if (i.status == IncidentStatus.NEW) i.status = IncidentStatus.ASSIGNED;
        if (i.assignedAt == null) i.assignedAt = now;
        for (Pick p : picks) {
            Unit u = units.get(p.unitId());
            Route r = routes.get(u.id);
            setStatus(u, UnitStatus.EN_ROUTE);
            u.incidentId = i.id;
            legs.put(u.id, new Leg(r, now, Math.max(1000, (long) (r.etaS() * 1000)), i.id, Purpose.TO_SCENE));
            assigned.get(i.id).add(u.id);
            listener.assignmentCreated(i, u, r, r.etaS());
            listener.unitUpdated(u, r);
        }
        listener.incidentUpdated(i);
        return true;
    }

    /**
     * A high-priority incident (score >= 60) with an unfilled slot may take an en-route unit from an incident whose priority is lower
     * by at least the configured margin. The robbed incident is re-queued and flagged.
     */
    private void preemptForCritical() {
        List<Incident> critical = open.values().stream()
                .filter(i -> i.priorityScore >= PREEMPT_MIN_SCORE && !pending(i).isEmpty())
                .sorted(Comparator.comparingDouble((Incident i) -> i.priorityScore).reversed()).toList();
        for (Incident hi : critical) {
            for (UnitType t : pending(hi)) {
                Unit best = null;
                double bestEta = Double.MAX_VALUE;
                for (Unit u : units.values()) {
                    if (u.type != t || u.status != UnitStatus.EN_ROUTE || u.incidentId == null) continue;
                    Incident lo = open.get(u.incidentId);
                    if (lo == null || lo.id == hi.id || lo.priorityScore + cfg.preemptMargin() > hi.priorityScore) continue;
                    double eta = etaFor(u, hi.point);
                    if (eta < bestEta && eta < 25 * 60) { bestEta = eta; best = u; }
                }
                if (best == null) continue;
                Incident lo = open.get(best.incidentId);
                assigned.get(lo.id).remove(best.id);
                lo.requeued = true;
                if (assigned.get(lo.id).isEmpty() && lo.firstArrivalAt == null) lo.status = IncidentStatus.NEW;
                Route r = routeFor(best, hi.point, now);
                store.preempt(best, lo, hi, r, strategy.name(), now);
                best.incidentId = hi.id;
                legs.put(best.id, new Leg(r, now, Math.max(1000, (long) (r.etaS() * 1000)), hi.id, Purpose.TO_SCENE));
                assigned.get(hi.id).add(best.id);
                if (hi.status == IncidentStatus.NEW) hi.status = IncidentStatus.ASSIGNED;
                if (hi.assignedAt == null) hi.assignedAt = now;
                listener.assignmentCreated(hi, best, r, r.etaS());
                listener.unitUpdated(best, r);
                listener.incidentUpdated(lo);
                listener.incidentUpdated(hi);
            }
        }
    }

    // ------------------------------------------------------------------ surge and mutual aid

    private void detectSurge() {
        if (surge == null || !cfg.surgeDetection()) return;
        Optional<SurgeCluster> c = surge.detect(open.values(), now);
        if (c.isEmpty()) return;
        SurgeCluster cl = c.get();
        boolean isNew = activeSurge == null;     // membership changes update the cluster; aid is requested once
        activeSurge = cl;
        for (Long id : cl.incidentIds()) {
            Incident i = open.get(id);
            if (i == null || cl.id().equals(i.surgeCluster)) continue;
            i.surgeCluster = cl.id();
            scorer.apply(i, now);
            store.updateIncident(i, "SURGE", "escalated: part of surge " + cl.id(), now);
            listener.incidentUpdated(i);
        }
        listener.surgeDetected(cl);
        if (isNew) requestMutualAid(cl);
    }

    private void requestMutualAid(SurgeCluster cl) {
        // Surges here are floods: send rescue specialists when the service has them.
        UnitType[] mix = fleetTypes().contains(UnitType.RESCUE_TEAM)
                ? new UnitType[]{UnitType.RESCUE_TEAM, UnitType.AMBULANCE, UnitType.AMBULANCE, UnitType.FIRE_ENGINE}
                : new UnitType[]{UnitType.FIRE_ENGINE, UnitType.AMBULANCE, UnitType.AMBULANCE, UnitType.POLICE};
        for (int k = 0; k < cfg.mutualAidUnits(); k++) {
            UnitType t = mix[k % mix.length];
            // Mutual aid arrives from outside the city core, 12 km from the cluster.
            double ang = rng.nextDouble() * 2 * Math.PI;
            GeoPoint from = cl.centre().offset(Math.sin(ang) * 12_000, Math.cos(ang) * 12_000);
            Unit u = new Unit(String.format("MA-%02d", ++mutualAidSeq), t, "Mutual aid (" + cl.areaName() + ")", from);
            u.mutualAid = true;
            u.status = UnitStatus.UNAVAILABLE;
            u.statusSince = now;
            mutualAidAt.put(u, now + cfg.mutualAidDelayMs());
            pendingMutualAid.add(u);
        }
    }

    private void releaseMutualAid() {
        for (Unit u : new ArrayList<>(pendingMutualAid)) {
            if (mutualAidAt.get(u) > now) continue;
            pendingMutualAid.remove(u);
            mutualAidAt.remove(u);
            u.status = UnitStatus.AVAILABLE;
            u.statusSince = now;
            u.updatedAt = now;
            units.put(u.id, u);
            store.addUnit(u, now);
            listener.unitUpdated(u, null);
        }
    }

    /** After the surge, mutual aid units go home as soon as they are idle. */
    private void releaseIdleMutualAid() {
        pendingMutualAid.clear();
        mutualAidAt.clear();
        for (Unit u : new ArrayList<>(units.values())) {
            if (u.mutualAid && u.status == UnitStatus.AVAILABLE && !legs.containsKey(u.id)) {
                units.remove(u.id);
                u.status = UnitStatus.UNAVAILABLE;
                u.statusSince = now;
                store.unitUpdated(u, now);
                listener.unitUpdated(u, null);
            }
        }
    }

    // ------------------------------------------------------------------ pre-positioning

    private void reposition() {
        List<Unit> idle = units.values().stream()
                .filter(u -> u.type == UnitType.AMBULANCE && u.status == UnitStatus.AVAILABLE && !u.mutualAid)
                .toList();
        if (idle.isEmpty()) return;
        Map<String, GeoPoint> posts = prepositioner.place(idle, now);
        List<Unit> moved = new ArrayList<>();
        for (Unit u : idle) {
            GeoPoint post = posts.get(u.id);
            if (post == null) continue;
            u.post = post;
            if (u.position.distanceTo(post) > 300 && !legs.containsKey(u.id)) {
                Route r = startLeg(u, post, null, Purpose.REPOSITION);
                listener.unitUpdated(u, r);
                moved.add(u);
            }
            store.unitUpdated(u, now);
        }
        if (!moved.isEmpty()) listener.prepositioned(moved);
    }

    // ------------------------------------------------------------------ controls and views

    public synchronized void setSpeed(double s) { speed = Math.max(0.5, Math.min(120, s)); listener.simState(state()); }
    public synchronized double speed() { return speed; }
    public synchronized void pause() { paused = true; listener.simState(state()); }
    public synchronized void resume() { paused = false; listener.simState(state()); }
    public synchronized boolean paused() { return paused; }
    public synchronized long now() { return now; }
    public synchronized void setNow(long t) { now = t; lastRescore = t; lastSnapshot = t; lastClockSave = t; }

    /** Restarts the clock (used by reset, when nothing is open): every periodic job is re-anchored to {@code t}. */
    public synchronized void restartClock(long t, double speed) {
        setNow(t);
        lastReposition = t - cfg.repositionEveryMs();
        lastStateEvent = t;
        this.speed = Math.max(0.5, Math.min(120, speed));
        paused = false;
        store.saveClock(t);
        listener.simState(state());
    }

    /**
     * Skips the simulated clock forward to the next {@code hour:minute} (IST), as if the world were frozen during the
     * skip: open incidents, units on the road and on-scene work keep their remaining time, so the skipped hours are
     * never counted as waiting or response time. Only the time of day (and therefore traffic) changes.
     */
    public synchronized long jumpTo(int hour, int minute) {
        var zone = com.example.dispatch.geo.TrafficModel.IST;
        var cur = java.time.Instant.ofEpochMilli(now).atZone(zone);
        var target = cur.withHour(hour).withMinute(minute).withSecond(0).withNano(0);
        if (!target.isAfter(cur)) target = target.plusDays(1);
        long t = target.toInstant().toEpochMilli();
        long dt = t - now;
        for (Incident i : open.values()) {
            i.createdAt += dt;
            if (i.assignedAt != null) i.assignedAt += dt;
            if (i.firstArrivalAt != null) i.firstArrivalAt += dt;
            store.updateIncident(i, null, null, t);
        }
        legs.replaceAll((id, l) -> new Leg(l.route(), l.startAt() + dt, l.durationMs(), l.incidentId(), l.purpose()));
        sceneUntil.replaceAll((id, until) -> until + dt);
        mutualAidAt.replaceAll((u, at) -> at + dt);
        for (Unit u : units.values()) { u.statusSince += dt; u.updatedAt += dt; }
        setNow(t);
        lastReposition = t - cfg.repositionEveryMs();   // re-plan standby posts for the new time of day
        for (Unit u : units.values()) { Leg l = legs.get(u.id); if (l != null) listener.unitUpdated(u, l.route()); }
        for (Incident i : open.values()) listener.incidentUpdated(i);
        store.saveClock(now);
        listener.simState(state());
        return dt;
    }
    public synchronized void setStrategy(AssignmentStrategy s) { strategy = s; }
    public synchronized AssignmentStrategy strategy() { return strategy; }
    public synchronized SurgeCluster activeSurge() { return activeSurge; }

    public synchronized State state() {
        int avail = (int) units.values().stream().filter(u -> u.status == UnitStatus.AVAILABLE).count();
        return new State(now, speed, paused, new com.example.dispatch.geo.TrafficModel().label(now), open.size(), avail,
                units.size(), activeSurge != null);
    }

    public synchronized List<Incident> openIncidents() {
        return open.values().stream().map(Incident::copy)
                .sorted(Comparator.comparingDouble((Incident i) -> i.priorityScore).reversed()).toList();
    }

    public synchronized Optional<Incident> openIncident(long id) {
        return Optional.ofNullable(open.get(id)).map(Incident::copy);
    }

    public synchronized List<Unit> units() { return units.values().stream().map(Unit::copy).toList(); }

    /** Current route of a moving unit (null when parked). */
    public synchronized Route routeOf(String unitId) {
        Leg l = legs.get(unitId);
        return l == null ? null : l.route();
    }

    public synchronized Long legStartOf(String unitId) {
        Leg l = legs.get(unitId);
        return l == null ? null : l.startAt();
    }

    public synchronized Long arrivalOf(String unitId) {
        Leg l = legs.get(unitId);
        return l == null ? null : l.arriveAt();
    }

    public synchronized List<String> assignedUnits(long incidentId) {
        return List.copyOf(assigned.getOrDefault(incidentId, Set.of()));
    }

    public synchronized List<UnitType> pendingTypes(long incidentId) {
        Incident i = open.get(incidentId);
        return i == null ? List.of() : pending(i);
    }
}
