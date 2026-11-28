package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

import java.util.List;

/** A drivable route: polyline, length, travel time (traffic applied) and which backend produced it. */
public record Route(List<GeoPoint> polyline, double distanceM, double etaS, String source) {

    /** Position after travelling the given fraction of the route's length. */
    public GeoPoint pointAt(double fraction) {
        if (polyline.size() == 1 || fraction <= 0) return polyline.get(0);
        if (fraction >= 1) return polyline.get(polyline.size() - 1);
        double total = 0;
        double[] seg = new double[polyline.size() - 1];
        for (int i = 0; i < seg.length; i++) { seg[i] = polyline.get(i).distanceTo(polyline.get(i + 1)); total += seg[i]; }
        double target = fraction * total;
        for (int i = 0; i < seg.length; i++) {
            if (target <= seg[i] || i == seg.length - 1) {
                return polyline.get(i).lerp(polyline.get(i + 1), seg[i] == 0 ? 1 : Math.min(1, target / seg[i]));
            }
            target -= seg[i];
        }
        return polyline.get(polyline.size() - 1);
    }
}
