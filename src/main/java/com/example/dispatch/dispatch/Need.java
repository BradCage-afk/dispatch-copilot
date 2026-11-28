package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.UnitType;

/** One unfilled unit slot of an incident. {@code priority} already includes any surge-mode adjustment. */
public record Need(long incidentId, UnitType type, double priority, long createdAt, GeoPoint point) {}
