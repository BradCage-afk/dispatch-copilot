package com.example.dispatch.sim;

import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Where the engine writes every state change. The live implementation is transactional JDBC;
 * the benchmark uses an in-memory store so thousands of simulated hours run in seconds.
 */
public interface DispatchStore {
    /** Persists a new incident with its first report and a CREATED event; assigns {@code i.id}. */
    long createIncident(Incident i, String reportText, long now);

    /** A duplicate report was merged into {@code i}. */
    void linkReport(Incident i, String reportText, String language, double lat, double lon, long now);

    /** Persists incident fields and factors, plus an audit event. */
    void updateIncident(Incident i, String eventKind, String detail, long now);

    /**
     * Claims all picked units for the incident in one transaction (row locks, status checks, assignment rows,
     * events). Returns false and changes nothing if any unit is no longer dispatchable.
     */
    boolean claim(Incident i, List<Pick> picks, Map<String, Route> routes, String strategy, long now);

    void preempt(Unit u, Incident from, Incident to, Route route, String strategy, long now);

    void unitArrived(Unit u, Incident i, long now);

    void unitCleared(Unit u, Incident i, long now);

    void unitUpdated(Unit u, long now);

    void incidentResolved(Incident i, Collection<Unit> released, String detail, long now);

    void positions(Collection<Unit> moved, long now);

    void snapshot(Collection<Unit> all, long now);

    void addUnit(Unit u, long now);

    void saveClock(long now);
}
