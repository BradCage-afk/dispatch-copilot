package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.UnitType;

/**
 * One unfilled unit slot of an incident. {@code priority} already includes any surge-mode adjustment;
 * {@code waitMs} is how long the incident has been waiting.
 */
public record Need(long incidentId, UnitType type, double priority, long createdAt, GeoPoint point, long waitMs) {
    public Need(long incidentId, UnitType type, double priority, long createdAt, GeoPoint point) {
        this(incidentId, type, priority, createdAt, point, 0);
    }
}
