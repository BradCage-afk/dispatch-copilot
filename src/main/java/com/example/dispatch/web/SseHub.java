package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;
import com.example.dispatch.sim.EngineListener;
import com.example.dispatch.sim.SimulationEngine;
import com.example.dispatch.sim.SurgeCluster;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.PreDestroy;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Broadcasts engine events over Server-Sent Events. Engine callbacks only enqueue; a single sender thread writes to
 * the clients, so a slow browser can never stall the simulation.
 */
@Component
public class SseHub implements EngineListener {
    private final DispatchSystem sys;
    private final List<SseEmitter> clients = new CopyOnWriteArrayList<>();
    private final ExecutorService sender = Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "sse-sender");
        t.setDaemon(true);
        return t;
    });

    public SseHub(DispatchSystem sys) { this.sys = sys; }

    @PostConstruct
    void register() { sys.listeners.add(this); }

    @PreDestroy
    void shutdown() { sys.listeners.remove(this); sender.shutdownNow(); }

    public SseEmitter subscribe() {
        SseEmitter e = new SseEmitter(0L);
        clients.add(e);
        e.onCompletion(() -> clients.remove(e));
        e.onTimeout(() -> clients.remove(e));
        e.onError(t -> clients.remove(e));
        Map<String, Object> hello = Dtos.state(sys.engine.state());
        sender.submit(() -> send(e, "sim.state", hello));
        return e;
    }

    public int clients() { return clients.size(); }

    public void publish(String event, Object data) {
        sender.submit(() -> { for (SseEmitter e : clients) send(e, event, data); });
    }

    private void send(SseEmitter e, String event, Object data) {
        try {
            e.send(SseEmitter.event().name(event).data(data));
        } catch (IOException | IllegalStateException ex) {
            clients.remove(e);
        }
    }

    // Engine callbacks run under the engine lock: build DTOs now (consistent snapshot), send later.
    @Override public void incidentCreated(Incident i) { publish("incident.created", Dtos.incident(i, sys.engine)); }
    @Override public void incidentUpdated(Incident i) { publish("incident.updated", Dtos.incident(i, sys.engine)); }
    @Override public void unitUpdated(Unit u, Route r) {
        publish("unit.updated", Map.of("units", List.of(Dtos.unit(u, r != null ? r : sys.engine.routeOf(u.id),
                sys.engine.arrivalOf(u.id), sys.engine.legStartOf(u.id)))));
    }
    @Override public void unitsMoved(Collection<Unit> moved) {
        publish("unit.updated", Map.of("moved", true, "simNow", sys.engine.now(), "units", moved.stream().map(Dtos::position).toList()));
    }
    @Override public void assignmentCreated(Incident i, Unit u, Route r, double eta) {
        publish("assignment.created", Map.of("incidentId", i.id, "unitId", u.id, "etaS", Math.round(eta),
                "route", Dtos.polyline(r.polyline()), "routeSource", r.source()));
    }
    @Override public void simState(SimulationEngine.State s) { publish("sim.state", Dtos.state(s)); }
    @Override public void surgeDetected(SurgeCluster c) { publish("surge.detected", c); }
    @Override public void surgeEnded(String id) { publish("surge.ended", Map.of("id", id)); }
    @Override public void prepositioned(Collection<Unit> moved) {
        publish("coverage.updated", Map.of("units", moved.stream().map(u -> u.id).toList()));
    }
}
