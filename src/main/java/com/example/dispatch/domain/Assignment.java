package com.example.dispatch.domain;

public record Assignment(long id, long incidentId, String unitId, String status, String strategy,
                         int etaS, int distanceM, String routeSource, long assignedAt, Long arrivedAt, Long endedAt) {}
