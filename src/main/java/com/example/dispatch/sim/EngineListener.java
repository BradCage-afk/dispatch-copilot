package com.example.dispatch.sim;

import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;

import java.util.Collection;

/** Receives engine events (the live app broadcasts them over SSE). Called while the engine lock is held. */
public interface EngineListener {
    default void incidentCreated(Incident i) {}
    default void incidentUpdated(Incident i) {}
    default void unitUpdated(Unit u, Route route) {}
    default void unitsMoved(Collection<Unit> moved) {}
    default void assignmentCreated(Incident i, Unit u, Route route, double etaS) {}
    default void simState(SimulationEngine.State s) {}
    default void surgeDetected(SurgeCluster c) {}
    default void surgeEnded(String clusterId) {}
    default void prepositioned(Collection<Unit> moved) {}

    EngineListener NONE = new EngineListener() {};
}
