package com.example.dispatch.dispatch;

/** A strategy decision: send this unit to this incident. */
public record Pick(long incidentId, String unitId, double etaS) {}
