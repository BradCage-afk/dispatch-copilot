package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;

import java.util.Collection;
import java.util.Optional;

/**
 * Links a new report to an open incident when it is close in space and time and the types are compatible.
 * Distance is measured between the best guesses, with the uncertainty of both pins added to the radius.
 */
public final class Deduplicator {
    private final double radiusM;
    private final long windowMs;

    public Deduplicator(double radiusM, long windowMs) {
        this.radiusM = radiusM;
        this.windowMs = windowMs;
    }

    public Optional<Incident> findDuplicate(IncidentType type, GeoPoint point, int uncertaintyM, long now,
                                            Collection<Incident> open) {
        Incident best = null;
        double bestD = Double.MAX_VALUE;
        for (Incident i : open) {
            if (!i.open() || now - i.createdAt > windowMs || !compatible(type, i.type)) continue;
            double allowed = radiusM + Math.min(200, (uncertaintyM + i.uncertaintyM) / 8.0);
            double d = point.distanceTo(i.point);
            if (d <= allowed && d < bestD) { best = i; bestD = d; }
        }
        return Optional.ofNullable(best);
    }

    /** Same type, or one side unclassified, or pairs callers often describe differently. */
    static boolean compatible(IncidentType a, IncidentType b) {
        if (a == b || a == IncidentType.OTHER || b == IncidentType.OTHER) return true;
        return pair(a, b, IncidentType.ACCIDENT, IncidentType.MEDICAL)
                || pair(a, b, IncidentType.RESCUE, IncidentType.FIRE)
                || pair(a, b, IncidentType.RESCUE, IncidentType.MEDICAL);
    }

    private static boolean pair(IncidentType a, IncidentType b, IncidentType x, IncidentType y) {
        return (a == x && b == y) || (a == y && b == x);
    }

    public double radiusM() { return radiusM; }

    public static GeoPoint mergePoint(Incident i, GeoPoint other, double otherConfidence) {
        double w1 = Math.max(0.05, i.locConfidence), w2 = Math.max(0.05, otherConfidence);
        return new GeoPoint((i.point.lat() * w1 + other.lat() * w2) / (w1 + w2),
                (i.point.lon() * w1 + other.lon() * w2) / (w1 + w2));
    }
}
