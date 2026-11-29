package com.example.dispatch.sim;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.SystemConfig;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.persistence.DbConfig;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Boots the whole system with no API keys and no network, plays scenarios and runs them to completion. */
class DemoScenarioIT {

    static DispatchSystem boot() {
        return new DispatchSystem(SystemConfig.offlineTest(DbConfig.h2Memory("demo-" + UUID.randomUUID())));
    }

    @Test
    void demoScenarioCompletesOffline() {
        try (DispatchSystem sys = boot()) {
            assertEquals("rules", sys.extractors.active());
            new ScenarioRunner(sys.pipeline).runNow("demo");
            List<Incident> open = sys.engine.openIncidents();
            for (Incident i : open) System.out.printf("  #%d %-8s %5.1f %-8s %-40s %s%n", i.id, i.type, i.priorityScore,
                    i.priorityLabel, i.locationName, i.status);
            assertTrue(open.size() >= 4, "demo should create several incidents (silk board fire is reported twice)");
            assertTrue(open.stream().anyMatch(i -> i.reportCount >= 2), "duplicate report should be merged");
            assertTrue(open.stream().allMatch(i -> i.status != IncidentStatus.NEW), "every incident gets units");

            for (int t = 0; t < 6 * 60 && !sys.engine.openIncidents().isEmpty(); t++) sys.engine.tick(20_000);
            assertTrue(sys.engine.openIncidents().isEmpty(), "all incidents resolve within 2 simulated hours");
            for (int t = 0; t < 200; t++) sys.engine.tick(20_000);
            assertTrue(sys.engine.units().stream().allMatch(u -> u.status == UnitStatus.AVAILABLE), "units return");

            long resolved = sys.daos.tx().read(c -> sys.daos.incidents().history(c,
                    new com.example.dispatch.persistence.HistoryFilter(null, IncidentStatus.RESOLVED, null, null, 0, 50))
                    .items().stream().filter(i -> !i.extractor.equals("history")).count());
            assertTrue(resolved >= 4);
        }
    }

    @Test
    void monsoonScenarioTriggersSurgeAndMutualAid() {
        try (DispatchSystem sys = boot()) {
            new ScenarioRunner(sys.pipeline).runNow("monsoon");
            for (Incident i : sys.engine.openIncidents()) System.out.printf("  #%d %-8s %5.1f r=%d %-40s %.4f,%.4f %s%n", i.id,
                    i.type, i.priorityScore, i.reportCount, i.locationName, i.point.lat(), i.point.lon(), i.locationPhrase);
            SurgeCluster c = sys.engine.activeSurge();
            assertTrue(c != null, "surge detected");
            System.out.println("  surge " + c.id() + " in " + c.areaName() + " with " + c.incidentIds().size() + " incidents");
            assertTrue(sys.engine.openIncidents().stream().anyMatch(i -> i.surgeCluster != null));
            for (int t = 0; t < 20; t++) sys.engine.tick(30_000);
            assertTrue(sys.engine.units().stream().anyMatch(u -> u.mutualAid), "mutual aid units appear after the delay");
        }
    }

    @Test
    void resetClearsLiveIncidentsAndSendsUnitsHome() {
        try (DispatchSystem sys = boot()) {
            new ScenarioRunner(sys.pipeline).runNow("monsoon");
            for (int t = 0; t < 30; t++) sys.engine.tick(30_000);   // units moving, snapshots and mutual aid exist
            sys.pipeline.process("Fire near Silk Board junction, smoke", "reset-key");
            sys.engine.setSpeed(55);
            sys.engine.pause();
            sys.reset();
            assertTrue(sys.engine.openIncidents().isEmpty(), "no open incidents after reset");
            assertEquals(sys.startTime(), sys.engine.now(), "clock back at the start time");
            assertEquals(sys.cfg.speed(), sys.engine.speed());
            assertFalse(sys.engine.paused());
            assertTrue(sys.engine.units().stream().allMatch(u -> u.status == UnitStatus.AVAILABLE && !u.mutualAid));
            assertEquals(12, sys.engine.units().size());
            assertTrue(sys.daos.tx().read(c -> sys.daos.assignments().findOpen(c)).isEmpty());
            // the same message id can be used again after a reset
            assertFalse(sys.pipeline.process("Fire near Silk Board junction, smoke", "reset-key").replayed());
        }
    }

    @Test
    void resetIsSafeWhileTheSimulationIsBusy() throws Exception {
        try (DispatchSystem sys = boot()) {
            java.util.concurrent.atomic.AtomicBoolean stop = new java.util.concurrent.atomic.AtomicBoolean();
            java.util.List<Throwable> errors = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
            Thread ticker = new Thread(() -> { while (!stop.get()) try { sys.engine.tick(60_000); } catch (Throwable t) { errors.add(t); } });
            Thread caller = new Thread(() -> { int k = 0; while (!stop.get()) try {
                sys.pipeline.process("Accident near Silk Board junction, two people injured #" + (k++), null); } catch (Throwable t) { errors.add(t); } });
            ticker.start();
            caller.start();
            for (int r = 0; r < 15; r++) { Thread.sleep(40); sys.reset(); }
            stop.set(true);
            ticker.join();
            caller.join();
            assertTrue(errors.isEmpty(), "errors during concurrent reset: " + errors);
            sys.reset();
            assertTrue(sys.engine.openIncidents().isEmpty());
        }
    }

    @Test
    void stateSurvivesRestart() {
        String name = "restart-" + UUID.randomUUID();
        long id;
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(
                new DbConfig("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1", "sa", "", 5)))) {
            id = sys.pipeline.process("Huge fire at Koramangala 5th block restaurant, smoke everywhere", null).incident().id;
            sys.engine.tick(60_000);
        }
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(
                new DbConfig("jdbc:h2:mem:" + name + ";DB_CLOSE_DELAY=-1", "sa", "", 5)))) {
            assertFalse(sys.engine.openIncident(id).isEmpty(), "open incident restored");
            assertFalse(sys.engine.assignedUnits(id).isEmpty(), "its units are still assigned");
            for (int t = 0; t < 400 && sys.engine.openIncident(id).isPresent(); t++) sys.engine.tick(20_000);
            assertTrue(sys.engine.openIncident(id).isEmpty(), "restored incident still completes");
        }
    }
}
