package com.example.dispatch.domain;

public record IncidentEvent(long id, long incidentId, long at, String kind, String unitId, String detail) {}
