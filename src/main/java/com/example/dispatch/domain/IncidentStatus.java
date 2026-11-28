package com.example.dispatch.domain;

public enum IncidentStatus {
    NEW, ASSIGNED, UNITS_EN_ROUTE, ON_SCENE, RESOLVED;

    public boolean open() { return this != RESOLVED; }
}
