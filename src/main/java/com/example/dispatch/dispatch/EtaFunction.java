package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;

@FunctionalInterface
public interface EtaFunction {
    double etaSeconds(GeoPoint from, GeoPoint to);
}
