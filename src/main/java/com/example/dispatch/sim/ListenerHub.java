package com.example.dispatch.sim;

import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/** Fans engine events out to any number of listeners (SSE hub, tests, metrics). */
public final class ListenerHub implements EngineListener {
    private final List<EngineListener> listeners = new CopyOnWriteArrayList<>();

    public void add(EngineListener l) { listeners.add(l); }

    public void remove(EngineListener l) { listeners.remove(l); }

    @Override public void incidentCreated(Incident i) { listeners.forEach(l -> l.incidentCreated(i)); }
    @Override public void incidentUpdated(Incident i) { listeners.forEach(l -> l.incidentUpdated(i)); }
    @Override public void unitUpdated(Unit u, Route r) { listeners.forEach(l -> l.unitUpdated(u, r)); }
    @Override public void unitsMoved(Collection<Unit> m) { listeners.forEach(l -> l.unitsMoved(m)); }
    @Override public void assignmentCreated(Incident i, Unit u, Route r, double eta) { listeners.forEach(l -> l.assignmentCreated(i, u, r, eta)); }
    @Override public void simState(SimulationEngine.State s) { listeners.forEach(l -> l.simState(s)); }
    @Override public void surgeDetected(SurgeCluster c) { listeners.forEach(l -> l.surgeDetected(c)); }
    @Override public void surgeEnded(String id) { listeners.forEach(l -> l.surgeEnded(id)); }
    @Override public void prepositioned(Collection<Unit> m) { listeners.forEach(l -> l.prepositioned(m)); }
}
