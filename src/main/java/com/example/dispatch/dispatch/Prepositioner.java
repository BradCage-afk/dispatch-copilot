package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;

import java.util.List;
import java.util.Map;

/** Chooses standby posts for idle units. */
public interface Prepositioner {
    Map<String, GeoPoint> place(List<Unit> idle, long now);
}
