package com.example.dispatch.geo;

import java.time.Instant;
import java.time.ZoneId;

/** Time-of-day travel-time multiplier for Bengaluru (rush hour vs. night). */
public final class TrafficModel {
    public static final ZoneId IST = ZoneId.of("Asia/Kolkata");

    public double multiplier(long simTimeMs) {
        int h = Instant.ofEpochMilli(simTimeMs).atZone(IST).getHour();
        if ((h >= 8 && h < 11) || (h >= 17 && h < 21)) return 1.6;
        if (h >= 22 || h < 6) return 0.8;
        return 1.15;
    }

    public String label(long simTimeMs) {
        double m = multiplier(simTimeMs);
        return m >= 1.5 ? "Rush hour" : m < 1 ? "Night" : "Daytime";
    }
}
