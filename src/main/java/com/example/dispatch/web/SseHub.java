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
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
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

    /** Recent events for clients that cannot hold a stream open (a proxy or tunnel that buffers it): they poll. */
    private static final int BUFFER = 4000;
    private final ArrayDeque<Object[]> recent = new ArrayDeque<>();   // {Long seq, String name, Object data}
    private long seq = 0;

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
        sender.submit(() -> {
            // A 2 KB comment first: tunnels and proxies (Cloudflare) hold small chunks until a buffer fills.
            try { e.send(SseEmitter.event().comment(" ".repeat(2048))); } catch (IOException | IllegalStateException ex) { clients.remove(e); return; }
            send(e, "sim.state", hello);
        });
        return e;
    }

    public int clients() { return clients.size(); }

    public void publish(String event, Object data) {
        synchronized (recent) {
            recent.addLast(new Object[] {++seq, event, data});
            if (recent.size() > BUFFER) recent.removeFirst();
        }
        sender.submit(() -> { for (SseEmitter e : clients) send(e, event, data); });
    }

    /**
     * Events after {@code since}, for polling clients. {@code reset} is true when the client is new (since &lt; 0) or
     * fell behind the buffer: it must reload its state, then continue from {@code seq}.
     */
    public Map<String, Object> since(long since) {
        Map<String, Object> out = new LinkedHashMap<>();
        List<Map<String, Object>> events = new ArrayList<>();
        synchronized (recent) {
            long oldest = recent.isEmpty() ? seq + 1 : (long) recent.peekFirst()[0];
            boolean reset = since < 0 || since > seq || since < oldest - 1;
            if (!reset) {
                for (Object[] e : recent) if ((long) e[0] > since) events.add(Map.of("name", e[1], "data", e[2]));
            }
            out.put("seq", seq);
            out.put("reset", reset);
        }
        out.put("events", events);
        return out;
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
