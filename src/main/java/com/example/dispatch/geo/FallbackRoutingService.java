package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

/** Tries each backend in order (OSRM, then graph, then haversine) and remembers which one answered last. */
public final class FallbackRoutingService implements RoutingService {
    private final List<RoutingService> chain;
    private final AtomicReference<String> lastUsed = new AtomicReference<>("none");

    public FallbackRoutingService(List<RoutingService> chain) { this.chain = chain; }

    @Override public String name() { return lastUsed.get(); }

    public List<String> backends() { return chain.stream().map(RoutingService::name).toList(); }

    @Override
    public Route route(GeoPoint from, GeoPoint to, long simTimeMs) {
        RuntimeException last = null;
        for (RoutingService r : chain) {
            try {
                Route route = r.route(from, to, simTimeMs);
                lastUsed.set(r.name());
                return route;
            } catch (RuntimeException e) {
                last = e;
            }
        }
        throw last != null ? last : new IllegalStateException("no routing backend");
    }
}
