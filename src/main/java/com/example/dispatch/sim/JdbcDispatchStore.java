package com.example.dispatch.sim;

import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitStatus;
import com.example.dispatch.geo.Route;
import com.example.dispatch.persistence.AssignmentDao;
import com.example.dispatch.persistence.Daos;
import com.example.dispatch.persistence.DataAccessException;
import com.example.dispatch.persistence.Snapshot;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.IntConsumer;

/** Transactional JDBC persistence for the live engine. Each method is one transaction. */
public final class JdbcDispatchStore implements DispatchStore {
    private final Daos d;
    /** Test hook: called after each unit is claimed inside the claim transaction (used to inject failures). */
    private volatile IntConsumer afterClaimHook = k -> { };

    public JdbcDispatchStore(Daos daos) { this.d = daos; }

    public void setAfterClaimHook(IntConsumer hook) { this.afterClaimHook = hook == null ? k -> { } : hook; }

    @Override
    public long createIncident(Incident i, String reportText, long now) {
        return d.tx().inTransaction(c -> {
            long id = d.incidents().insert(c, i);
            d.incidents().replaceFactors(c, id, i.factors);
            d.incidents().insertReport(c, id, reportText, i.language, i.point.lat(), i.point.lon(), true, now);
            d.events().insert(c, id, now, "CREATED", null, String.format("%s sev %d, priority %.1f (%s) at %s",
                    i.type, i.severity, i.priorityScore, i.priorityLabel, i.locationName));
            return id;
        });
    }

    @Override
    public void linkReport(Incident i, String reportText, String language, double lat, double lon, long now) {
        d.tx().run(c -> {
            d.incidents().update(c, i);
            d.incidents().replaceFactors(c, i.id, i.factors);
            d.incidents().insertReport(c, i.id, reportText, language, lat, lon, false, now);
            d.events().insert(c, i.id, now, "REPORT_LINKED", null,
                    "duplicate report merged (" + i.reportCount + " reports), priority " + i.priorityScore);
        });
    }

    @Override
    public void updateIncident(Incident i, String eventKind, String detail, long now) {
        d.tx().run(c -> {
            d.incidents().update(c, i);
            d.incidents().replaceFactors(c, i.id, i.factors);
            if (eventKind != null) d.events().insert(c, i.id, now, eventKind, null, detail == null ? eventKind : detail);
        });
    }

    /**
     * Claims every picked unit or none. Each unit row is locked with SELECT ... FOR UPDATE, then checked:
     * it must be dispatchable and hold no open assignment. Any conflict rolls the whole transaction back.
     */
    @Override
    public boolean claim(Incident i, List<Pick> picks, Map<String, Route> routes, String strategy, long now) {
        try {
            d.tx().run(c -> claimIn(c, i, picks, routes, strategy, now));
            return true;
        } catch (ClaimConflictException e) {
            return false;
        } catch (DataAccessException e) {
            if (e.getCause() instanceof ClaimConflictException) return false;
            throw e;
        }
    }

    private void claimIn(Connection c, Incident i, List<Pick> picks, Map<String, Route> routes, String strategy, long now)
            throws SQLException {
        int k = 0;
        for (Pick p : picks) {
            Unit u = d.units().lockById(c, p.unitId())
                    .orElseThrow(() -> new ClaimConflictException("unknown unit " + p.unitId()));
            if (!u.status.dispatchable() || d.assignments().countOpenForUnit(c, u.id) > 0) {
                throw new ClaimConflictException("unit " + u.id + " is " + u.status);
            }
            Route r = routes.get(u.id);
            u.status = UnitStatus.EN_ROUTE;
            u.incidentId = i.id;
            u.statusSince = now;
            u.updatedAt = now;
            d.units().update(c, u);
            d.assignments().insert(c, i.id, u.id, strategy, (int) Math.round(r == null ? p.etaS() : r.etaS()),
                    (int) Math.round(r == null ? 0 : r.distanceM()), r == null ? "estimate" : r.source(), now);
            d.events().insert(c, i.id, now, "ASSIGNED", u.id, String.format("%s dispatched, ETA %d min via %s (%s)",
                    u.id, Math.round((r == null ? p.etaS() : r.etaS()) / 60), r == null ? "estimate" : r.source(), strategy));
            afterClaimHook.accept(++k);
        }
        Incident copy = i.copy();
        if (copy.status == IncidentStatus.NEW) copy.status = IncidentStatus.ASSIGNED;
        if (copy.assignedAt == null) copy.assignedAt = now;
        d.incidents().update(c, copy);
    }

    @Override
    public void preempt(Unit u, Incident from, Incident to, Route route, String strategy, long now) {
        d.tx().run(c -> {
            d.units().lockById(c, u.id);
            d.assignments().end(c, from.id, u.id, AssignmentDao.PREEMPTED, now);
            Unit copy = u.copy();
            copy.incidentId = to.id;
            copy.updatedAt = now;
            d.units().update(c, copy);
            d.assignments().insert(c, to.id, u.id, strategy + "+preempt", (int) route.etaS(), (int) route.distanceM(),
                    route.source(), now);
            from.requeued = true;
            d.incidents().update(c, from);
            Incident toCopy = to.copy();
            if (toCopy.status == IncidentStatus.NEW) toCopy.status = IncidentStatus.ASSIGNED;
            if (toCopy.assignedAt == null) toCopy.assignedAt = now;
            d.incidents().update(c, toCopy);
            d.events().insert(c, from.id, now, "PREEMPTED", u.id, u.id + " diverted to critical incident #" + to.id + "; re-queued");
            d.events().insert(c, to.id, now, "ASSIGNED", u.id, u.id + " diverted from #" + from.id + " (preemption)");
        });
    }

    @Override
    public void unitArrived(Unit u, Incident i, long now) {
        d.tx().run(c -> {
            d.units().update(c, u);
            d.assignments().markArrived(c, i.id, u.id, now);
            d.incidents().update(c, i);
            d.events().insert(c, i.id, now, "ARRIVED", u.id, u.id + " on scene");
        });
    }

    @Override
    public void unitCleared(Unit u, Incident i, long now) {
        d.tx().run(c -> {
            d.assignments().end(c, i.id, u.id, AssignmentDao.COMPLETED, now);
            d.events().insert(c, i.id, now, "CLEARED", u.id, u.id + " finished on scene");
        });
    }

    @Override
    public void unitUpdated(Unit u, long now) {
        d.tx().run(c -> d.units().update(c, u));
    }

    @Override
    public void incidentResolved(Incident i, Collection<Unit> released, String detail, long now) {
        d.tx().run(c -> {
            for (Unit u : released) {
                d.assignments().end(c, i.id, u.id, u.status == UnitStatus.ON_SCENE || u.status == UnitStatus.RETURNING
                        ? AssignmentDao.COMPLETED : AssignmentDao.CANCELLED, now);
                d.units().update(c, u);
            }
            d.incidents().update(c, i);
            d.events().insert(c, i.id, now, "RESOLVED", null, detail);
        });
    }

    @Override
    public void positions(Collection<Unit> moved, long now) {
        d.tx().run(c -> d.units().updatePositions(c, moved));
    }

    @Override
    public void snapshot(Collection<Unit> all, long now) {
        List<Snapshot> s = new ArrayList<>();
        for (Unit u : all) s.add(new Snapshot(now, u.id, u.position.lat(), u.position.lon(), u.status.name()));
        d.tx().run(c -> d.snapshots().insertBatch(c, s));
    }

    @Override
    public void addUnit(Unit u, long now) {
        d.tx().run(c -> {
            if (d.units().findById(c, u.id).isEmpty()) d.units().insert(c, u); else d.units().update(c, u);
        });
    }

    @Override
    public void saveClock(long now) {
        d.tx().run(c -> d.sim().putState(c, "clock", Long.toString(now)));
    }
}
