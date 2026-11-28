package com.example.dispatch.persistence;

import com.example.dispatch.TestData;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityFactor;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.geo.Gazetteer;
import com.example.dispatch.sim.Fleet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** DAO behaviour against H2: CRUD, transactions and rollback, constraints, pagination, aggregates. */
class DaoTest {
    Database db;
    Daos d;

    @BeforeEach
    void setUp() {
        db = new Database(DbConfig.h2Memory("dao-" + UUID.randomUUID()));
        SchemaInitializer.apply(db);
        SchemaInitializer.apply(db);   // idempotent
        d = Daos.jdbc(db);
        d.tx().run(c -> {
            d.places().insertBatch(c, Gazetteer.loadBundled());
            d.units().insertBatch(c, Fleet.seed(0));
        });
    }

    @AfterEach
    void tearDown() { db.close(); }

    @Test
    void incidentCrudWithFactorsReportsAndEvents() {
        Incident i = TestData.incident(IncidentType.FIRE, 4, 12.93, 77.62);
        i.placeId = "koramangala";
        i.factors = List.of(new PriorityFactor("severity", 0.75, 0.45, 33.8, "sev 4"));
        long id = d.tx().inTransaction(c -> {
            long k = d.incidents().insert(c, i);
            d.incidents().replaceFactors(c, k, i.factors);
            d.incidents().insertReport(c, k, "fire!", "English", 12.93, 77.62, true, 1000);
            d.events().insert(c, k, 1000, "CREATED", null, "created");
            return k;
        });
        Incident back = d.tx().read(c -> d.incidents().findById(c, id)).orElseThrow();
        assertEquals(IncidentType.FIRE, back.type);
        assertEquals(1, back.factors.size());
        assertEquals("koramangala", back.placeId);
        back.status = IncidentStatus.RESOLVED;
        back.resolvedAt = 5000L;
        d.tx().run(c -> d.incidents().update(c, back));
        assertEquals(IncidentStatus.RESOLVED, d.tx().read(c -> d.incidents().findById(c, id)).orElseThrow().status);
        assertEquals(1, d.tx().read(c -> d.incidents().findReports(c, id)).size());
        assertEquals(1, d.tx().read(c -> d.events().findByIncident(c, id)).size());
        assertTrue(d.tx().read(c -> d.incidents().findOpenByPriority(c)).isEmpty());
    }

    @Test
    void failedTransactionRollsBackEveryStep() {
        Incident i = TestData.incident(IncidentType.MEDICAL, 3, 12.97, 77.59);
        assertThrows(RuntimeException.class, () -> d.tx().run(c -> {
            long k = d.incidents().insert(c, i);
            d.incidents().insertReport(c, k, "x", "English", 0, 0, true, 0);
            throw new IllegalStateException("boom");
        }));
        assertEquals(0L, (long) d.tx().<Long>read(c -> d.incidents().count(c)));
    }

    @Test
    void constraintsAreEnforced() {
        Incident a = TestData.incident(IncidentType.FIRE, 3, 12.9, 77.6);
        a.sourceKey = "msg-1";
        d.tx().run(c -> d.incidents().insert(c, a));
        Incident b = TestData.incident(IncidentType.FIRE, 3, 12.9, 77.6);
        b.sourceKey = "msg-1";
        assertThrows(DataAccessException.class, () -> d.tx().run(c -> d.incidents().insert(c, b)), "unique source_key");
        Incident bad = TestData.incident(IncidentType.FIRE, 9, 12.9, 77.6);
        assertThrows(DataAccessException.class, () -> d.tx().run(c -> d.incidents().insert(c, bad)), "severity check");
        assertThrows(DataAccessException.class, () -> d.tx().run(c ->
                d.assignments().insert(c, 999_999, "AMB-01", "x", 1, 1, "graph", 0)), "foreign key");
    }

    @Test
    void historyIsFilteredAndPaginated() {
        List<Incident> batch = new ArrayList<>();
        for (int k = 0; k < 57; k++) {
            Incident i = TestData.incident(k % 3 == 0 ? IncidentType.CRIME : IncidentType.MEDICAL, 2, 12.9, 77.6);
            i.createdAt = 1_000L * k;
            batch.add(i);
        }
        d.tx().run(c -> d.incidents().insertBatch(c, batch));
        Page<Incident> p0 = d.tx().read(c -> d.incidents().history(c, new HistoryFilter(IncidentType.CRIME, null, null, null, 0, 10)));
        assertEquals(19, p0.total());
        assertEquals(10, p0.items().size());
        Page<Incident> p1 = d.tx().read(c -> d.incidents().history(c, new HistoryFilter(IncidentType.CRIME, null, null, null, 1, 10)));
        assertEquals(9, p1.items().size());
        assertTrue(p0.items().get(0).createdAt > p0.items().get(9).createdAt, "newest first");
        Page<Incident> window = d.tx().read(c -> d.incidents().history(c, new HistoryFilter(null, null, 10_000L, 20_000L, 0, 50)));
        assertEquals(10, window.total());
    }

    @Test
    void unitRowLockAndAggregates() {
        Unit u = d.tx().inTransaction(c -> d.units().lockById(c, "AMB-01")).orElseThrow();
        assertEquals(UnitStatus.AVAILABLE, u.status);
        assertEquals(12, (int) d.tx().<Integer>read(c -> d.units().countByStatus(c, UnitStatus.AVAILABLE)));
        var s = d.tx().read(c -> d.incidents().summary(c));
        assertEquals(0L, s.get("total"));
        d.tx().run(c -> d.sim().putState(c, "clock", "5"));
        d.tx().run(c -> d.sim().putState(c, "clock", "6"));
        assertEquals("6", d.tx().read(c -> d.sim().getState(c, "clock")).orElseThrow());
    }
}
