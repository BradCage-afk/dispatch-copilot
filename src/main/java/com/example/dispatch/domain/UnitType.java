package com.example.dispatch.domain;

public enum UnitType {
    AMBULANCE("AMB"), FIRE_ENGINE("FIRE"), POLICE("POL");

    public final String prefix;

    UnitType(String prefix) { this.prefix = prefix; }
}
