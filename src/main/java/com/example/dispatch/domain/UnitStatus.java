package com.example.dispatch.domain;

public enum UnitStatus {
    AVAILABLE, EN_ROUTE, ON_SCENE, RETURNING, UNAVAILABLE;

    /** Units that may be given a new assignment (returning units are recalled). */
    public boolean dispatchable() { return this == AVAILABLE || this == RETURNING; }
}
