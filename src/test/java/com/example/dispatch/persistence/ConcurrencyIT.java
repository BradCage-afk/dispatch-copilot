package com.example.dispatch.persistence;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.SystemConfig;
import com.example.dispatch.TestData;
import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.UnitStatus;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/** Row locking and rollback under real concurrency against H2. */
class ConcurrencyIT {

    @Test
    void concurrentClaimsNeverDoubleBookAUnit() throws Exception {
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(DbConfig.h2Memory("cc-" + UUID.randomUUID())))) {
            int threads = 16;
            List<Incident> incidents = new ArrayList<>();
            for (int k = 0; k < threads; k++) {
                Incident i = TestData.incident(IncidentType.MEDICAL, 3, 12.93, 77.62);
                sys.daos.tx().run(c -> sys.daos.incidents().insert(c, i));
                incidents.add(i);
            }
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch go = new CountDownLatch(1);
            AtomicInteger wins = new AtomicInteger();
            List<Future<?>> fs = new ArrayList<>();
            for (Incident i : incidents) {
                // Every thread races for the same two ambulances in one claim.
                fs.add(pool.submit(() -> {
                    go.await();
                    if (sys.store.claim(i, List.of(new Pick(i.id, "AMB-01", 100), new Pick(i.id, "AMB-02", 100)),
                            Map.of(), "test", 1000)) wins.incrementAndGet();
                    return null;
                }));
            }
            go.countDown();
            for (Future<?> f : fs) f.get(30, TimeUnit.SECONDS);
            pool.shutdown();
            assertEquals(1, wins.get(), "exactly one claim wins");
            assertEquals(2, openAssignments(sys), "two assignment rows, no duplicates");
            assertEquals(1, maxOpenPerUnit(sys));
        }
    }

    @Test
    void failedAssignmentRollsBackCompletely() {
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(DbConfig.h2Memory("rb-" + UUID.randomUUID())))) {
            Incident i = TestData.incident(IncidentType.FIRE, 4, 12.93, 77.62);
            sys.daos.tx().run(c -> sys.daos.incidents().insert(c, i));
            sys.store.setAfterClaimHook(k -> { if (k == 2) throw new IllegalStateException("crash after second unit"); });
            assertThrows(IllegalStateException.class, () -> sys.store.claim(i,
                    List.of(new Pick(i.id, "FIRE-01", 1), new Pick(i.id, "FIRE-02", 1), new Pick(i.id, "AMB-01", 1)), Map.of(), "t", 5));
            sys.store.setAfterClaimHook(null);
            assertEquals(0, openAssignments(sys), "no assignment rows survive");
            for (String u : List.of("FIRE-01", "FIRE-02", "AMB-01")) {
                assertEquals(UnitStatus.AVAILABLE, sys.daos.tx().read(c -> sys.daos.units().findById(c, u)).orElseThrow().status);
            }
            assertTrue(sys.daos.tx().read(c -> sys.daos.events().findByIncident(c, i.id)).isEmpty(), "no events either");
        }
    }

    @Test
    void manyThreadsSubmittingMessagesNeverDoubleBook() throws Exception {
        try (DispatchSystem sys = new DispatchSystem(SystemConfig.offlineTest(DbConfig.h2Memory("mt-" + UUID.randomUUID())))) {
            String[] msgs = {"Fire near Silk Board junction, smoke", "Accident at Hebbal flyover, rider bleeding",
                    "Old man unconscious near Majestic", "Chain snatching near Jayanagar police station",
                    "Flood water entering houses in Bellandur", "कोरमंगला में आग लगी है",
                    "Whitefield alli kallatana aagide", "Bus collision near Tin Factory, 5 people injured"};
            ExecutorService pool = Executors.newFixedThreadPool(12);
            List<Future<?>> fs = new ArrayList<>();
            for (int k = 0; k < 120; k++) {
                String m = msgs[k % msgs.length] + " #" + k;
                fs.add(pool.submit(() -> sys.pipeline.process(m, null)));
                if (k % 10 == 0) fs.add(pool.submit(() -> { sys.engine.tick(30_000); return null; }));
            }
            for (Future<?> f : fs) f.get(60, TimeUnit.SECONDS);
            pool.shutdown();
            assertEquals(1, Math.max(1, maxOpenPerUnit(sys)), "a unit never holds two open assignments");
            long busyUnits = sys.engine.units().stream().filter(u -> u.status == UnitStatus.EN_ROUTE || u.status == UnitStatus.ON_SCENE).count();
            assertEquals(busyUnits, distinctUnitsWithOpenAssignments(sys), "engine and database agree");
        }
    }

    static int openAssignments(DispatchSystem sys) {
        return sys.daos.tx().read(c -> sys.daos.assignments().findOpen(c)).size();
    }

    static int maxOpenPerUnit(DispatchSystem sys) {
        return sys.daos.tx().read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COALESCE(MAX(n), 0) FROM (SELECT unit_id, COUNT(*) n FROM assignments "
                    + "WHERE status IN ('ACTIVE','ARRIVED') GROUP BY unit_id) t"); ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        });
    }

    static long distinctUnitsWithOpenAssignments(DispatchSystem sys) {
        return sys.daos.tx().read(c -> sys.daos.assignments().findOpen(c)).stream().map(a -> a.unitId()).distinct().count();
    }
}
