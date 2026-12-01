package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;

@FunctionalInterface
public interface EtaFunction {
    double etaSeconds(GeoPoint from, GeoPoint to);

    /** Travel time for a specific unit (its type may be faster or slower than a car). */
    default double etaFor(Unit u, GeoPoint to) { return etaSeconds(u.position, to); }
}
