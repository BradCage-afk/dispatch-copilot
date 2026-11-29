package com.example.dispatch.sim;

import com.example.dispatch.TestData;
import com.example.dispatch.dispatch.AssignmentStrategy;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.domain.UnitType;
import com.example.dispatch.geo.GraphRoutingService;
import com.example.dispatch.geo.RoadGraph;
import com.example.dispatch.geo.TrafficModel;
import com.example.dispatch.geo.TravelTimeOracle;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** Engine state machine with the in-memory store (no database). */
class EngineTransitionsTest {
    static final RoadGraph G = RoadGraph.loadBundled();
    static final long T0 = 1_795_869_000_000L;

    static SimulationEngine engine(List<Unit> units, EngineConfig cfg, EngineListener l) {
        TrafficModel tm = new TrafficModel();
        SimulationEngine e = new SimulationEngine(new InMemoryDispatchStore(), l, AssignmentStrategy.byName("hungarian-batch"),
                new GraphRoutingService(G, tm), new TravelTimeOracle(G, tm), cfg, null, null, T0);
        e.addUnits(units);
        return e;
    }

    static EngineConfig plain() { return EngineConfig.defaults().withPrepositioning(false).withSurge(false); }

    @Test void unitAndIncidentLifecycles() {
        List<String> seen = new ArrayList<>();
        EngineListener rec = new EngineListener() {
            @Override public void incidentUpdated(Incident i) { if (seen.isEmpty() || !seen.get(seen.size() - 1).equals(i.status.name())) seen.add(i.status.name()); }
        };
        SimulationEngine e = engine(Fleet.seed(T0), plain(), rec);
        Incident i = TestData.incident(IncidentType.MEDICAL, 3, 12.9352, 77.6245);
        long id = e.submit(i, "test").incident().id;
        assertEquals(IncidentStatus.ASSIGNED, e.openIncident(id).orElseThrow().status);
        String amb = e.assignedUnits(id).get(0);
        List<UnitStatus> unitStates = new ArrayList<>();
        for (int t = 0; t < 2000 && e.openIncident(id).isPresent() || t < 3000; t++) {
            e.tick(5_000);
            UnitStatus s = e.units().stream().filter(u -> u.id.equals(amb)).findFirst().orElseThrow().status;
            if (unitStates.isEmpty() || unitStates.get(unitStates.size() - 1) != s) unitStates.add(s);
            if (e.openIncident(id).isEmpty() && s == UnitStatus.AVAILABLE) break;
        }
        assertEquals(List.of(UnitStatus.EN_ROUTE, UnitStatus.ON_SCENE, UnitStatus.RETURNING, UnitStatus.AVAILABLE), unitStates);
        assertTrue(seen.containsAll(List.of("ASSIGNED", "UNITS_EN_ROUTE", "ON_SCENE", "RESOLVED")), seen.toString());
        assertTrue(seen.indexOf("UNITS_EN_ROUTE") < seen.indexOf("ON_SCENE"));
    }

    @Test void criticalIncidentPreemptsLowPriorityUnit() {
        Unit only = new Unit("AMB-01", UnitType.AMBULANCE, "St John's", new com.example.dispatch.domain.GeoPoint(12.93059, 77.61862));
        SimulationEngine e = engine(List.of(only), plain(), EngineListener.NONE);
        Incident minor = TestData.incident(IncidentType.MEDICAL, 1, 12.9352, 77.6245);
        long lo = e.submit(minor, "minor").incident().id;
        e.tick(5_000);
        assertEquals(List.of("AMB-01"), e.assignedUnits(lo));
        Incident cardiac = TestData.incident(IncidentType.MEDICAL, 5, 12.9480, 77.6330);
        cardiac.people = 2;
        cardiac.hazards.add(Hazard.UNCONSCIOUS);
        long hi = e.submit(cardiac, "critical").incident().id;
        assertEquals(List.of("AMB-01"), e.assignedUnits(hi), "unit diverted");
        Incident robbed = e.openIncident(lo).orElseThrow();
        assertTrue(robbed.requeued, "preempted incident is flagged");
        assertTrue(e.assignedUnits(lo).isEmpty(), "and re-queued");
    }

    @Test void noPreemptionWhenDisabled() {
        Unit only = new Unit("AMB-01", UnitType.AMBULANCE, "x", new com.example.dispatch.domain.GeoPoint(12.93059, 77.61862));
        SimulationEngine e = engine(List.of(only), plain().withPreemption(false), EngineListener.NONE);
        long lo = e.submit(TestData.incident(IncidentType.MEDICAL, 1, 12.9352, 77.6245), "minor").incident().id;
        Incident c = TestData.incident(IncidentType.MEDICAL, 5, 12.9480, 77.6330);
        c.hazards.add(Hazard.UNCONSCIOUS);
        long hi = e.submit(c, "critical").incident().id;
        assertEquals(List.of("AMB-01"), e.assignedUnits(lo));
        assertTrue(e.assignedUnits(hi).isEmpty());
    }

    @Test void manualApprovalModeRecommendsFirst() {
        SimulationEngine e = engine(Fleet.seed(T0), plain().withAutoApprove(false), EngineListener.NONE);
        long id = e.submit(TestData.incident(IncidentType.FIRE, 3, 12.9352, 77.6245), "fire").incident().id;
        assertTrue(e.assignedUnits(id).isEmpty());
        assertFalse(e.recommendations().get(id).isEmpty());
        assertTrue(e.approve(id));
        assertFalse(e.assignedUnits(id).isEmpty());
    }

    @Test void timeJumpFreezesOpenWorkInsteadOfAgingIt() {
        SimulationEngine e = engine(Fleet.seed(T0), plain(), EngineListener.NONE);
        long id = e.submit(TestData.incident(IncidentType.MEDICAL, 3, 12.9352, 77.6245), "x").incident().id;
        e.tick(5_000);
        String unit = e.assignedUnits(id).get(0);
        long remainingBefore = e.arrivalOf(unit) - e.now();
        long waitedBefore = e.now() - e.openIncident(id).orElseThrow().createdAt;
        long skipped = e.jumpTo(3, 0);
        assertTrue(skipped > 0);
        assertEquals(remainingBefore, e.arrivalOf(unit) - e.now(), "unit still has the same distance to go");
        assertEquals(waitedBefore, e.now() - e.openIncident(id).orElseThrow().createdAt, "skipped hours are not waiting time");
        for (int t = 0; t < 2000 && e.openIncident(id).isPresent(); t++) e.tick(5_000);
        assertTrue(e.openIncident(id).isEmpty());
    }

    @Test void deterministicWithSeed() {
        long[] a = run(), b = run();
        assertArrayEquals(a, b);
    }

    long[] run() {
        SimulationEngine e = engine(Fleet.seed(T0), plain(), EngineListener.NONE);
        long[] out = new long[3];
        for (int k = 0; k < 3; k++) e.submit(TestData.incident(IncidentType.values()[k], 3, 12.93 + k * 0.01, 77.6), "x");
        for (int t = 0; t < 400; t++) e.tick(5_000);
        for (int k = 0; k < 3; k++) out[k] = e.units().get(k).statusSince;
        return out;
    }
}
