package com.example.dispatch.sim;

import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Store for benchmark runs: assigns ids and records resolved incidents for the metrics, nothing else. */
public final class InMemoryDispatchStore implements DispatchStore {
    private long nextId = 1;
    private final List<Incident> all = new ArrayList<>();
    private int preemptions;

    @Override public long createIncident(Incident i, String reportText, long now) { i.id = nextId++; all.add(i); return i.id; }
    @Override public void linkReport(Incident i, String t, String l, double lat, double lon, long now) {}
    @Override public void updateIncident(Incident i, String k, String d, long now) {}
    @Override public boolean claim(Incident i, List<Pick> picks, Map<String, Route> routes, String s, long now) { return true; }
    @Override public void preempt(Unit u, Incident from, Incident to, Route r, String s, long now) { preemptions++; }
    @Override public void unitArrived(Unit u, Incident i, long now) {}
    @Override public void unitCleared(Unit u, Incident i, long now) {}
    @Override public void unitUpdated(Unit u, long now) {}
    @Override public void incidentResolved(Incident i, Collection<Unit> released, String d, long now) {}
    @Override public void positions(Collection<Unit> moved, long now) {}
    @Override public void snapshot(Collection<Unit> all, long now) {}
    @Override public void addUnit(Unit u, long now) {}
    @Override public void saveClock(long now) {}

    public List<Incident> incidents() { return all; }

    public int preemptions() { return preemptions; }
}
