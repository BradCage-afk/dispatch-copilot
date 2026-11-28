package com.example.dispatch.domain;

public record GeoPoint(double lat, double lon) {
    private static final double R = 6_371_000.0;

    /** Great-circle distance in meters. */
    public double distanceTo(GeoPoint o) {
        double dLat = Math.toRadians(o.lat - lat), dLon = Math.toRadians(o.lon - lon);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat)) * Math.cos(Math.toRadians(o.lat)) * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        return 2 * R * Math.asin(Math.min(1, Math.sqrt(a)));
    }

    /** Point moved by the given meters north and east (small-distance approximation). */
    public GeoPoint offset(double northM, double eastM) {
        double dLat = northM / 111_320.0;
        double dLon = eastM / (111_320.0 * Math.cos(Math.toRadians(lat)));
        return new GeoPoint(lat + dLat, lon + dLon);
    }

    public GeoPoint lerp(GeoPoint o, double t) {
        return new GeoPoint(lat + (o.lat - lat) * t, lon + (o.lon - lon) * t);
    }
}
