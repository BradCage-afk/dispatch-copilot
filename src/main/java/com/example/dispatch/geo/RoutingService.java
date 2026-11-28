package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

public interface RoutingService {
    String name();

    /** Route at the given simulated time (used for the traffic multiplier). */
    Route route(GeoPoint from, GeoPoint to, long simTimeMs);
}
