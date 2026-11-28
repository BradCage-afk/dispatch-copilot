package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

import java.util.List;

/** Last-resort estimate: straight-line distance with an urban detour factor and an average city speed. */
public final class HaversineRoutingService implements RoutingService {
    static final double DETOUR = 1.35, URBAN_MPS = 22 / 3.6;
    private final TrafficModel traffic;

    public HaversineRoutingService(TrafficModel traffic) { this.traffic = traffic; }

    @Override public String name() { return "haversine"; }

    @Override
    public Route route(GeoPoint from, GeoPoint to, long simTimeMs) {
        double d = from.distanceTo(to) * DETOUR;
        return new Route(List.of(from, to), d, d / URBAN_MPS * traffic.multiplier(simTimeMs), name());
    }
}
