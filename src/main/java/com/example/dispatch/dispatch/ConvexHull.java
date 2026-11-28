package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Andrew's monotone chain convex hull (lon as x, lat as y). */
public final class ConvexHull {
    private ConvexHull() {}

    public static List<GeoPoint> of(List<GeoPoint> in) {
        List<GeoPoint> p = new ArrayList<>(in);
        p.sort(Comparator.comparingDouble(GeoPoint::lon).thenComparingDouble(GeoPoint::lat));
        if (p.size() < 3) return p;
        List<GeoPoint> h = new ArrayList<>();
        for (int pass = 0; pass < 2; pass++) {
            int start = h.size();
            for (GeoPoint q : p) {
                while (h.size() >= start + 2 && cross(h.get(h.size() - 2), h.get(h.size() - 1), q) <= 0) h.remove(h.size() - 1);
                h.add(q);
            }
            h.remove(h.size() - 1);
            java.util.Collections.reverse(p);
        }
        return h;
    }

    private static double cross(GeoPoint o, GeoPoint a, GeoPoint b) {
        return (a.lon() - o.lon()) * (b.lat() - o.lat()) - (a.lat() - o.lat()) * (b.lon() - o.lon());
    }
}
