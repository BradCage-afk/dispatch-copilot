package com.example.dispatch.sim;

import com.example.dispatch.domain.GeoPoint;

import java.util.List;

/** A detected spatiotemporal cluster of reports. {@code hull} is a convex outline for the map. */
public record SurgeCluster(String id, List<Long> incidentIds, GeoPoint centre, double radiusM, List<GeoPoint> hull,
                           String areaName, long detectedAt) {}
