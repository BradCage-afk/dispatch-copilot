package com.example.dispatch.domain;

/**
 * Response unit types. {@code travelFactor} scales road travel time: bike ambulances weave through traffic
 * (much faster at rush hour), heavy rescue trucks are slower.
 */
public enum UnitType {
    AMBULANCE("AMB", 1.0, 1.0),
    FIRE_ENGINE("FIRE", 1.0, 1.0),
    POLICE("POL", 0.95, 0.95),
    /** Motorcycle first responder: first aid and triage, cannot transport a patient. */
    BIKE_AMBULANCE("BIKE", 0.8, 0.6),
    /** State Disaster Response Force team: flood, collapse and confined-space rescue. */
    RESCUE_TEAM("RESC", 1.1, 1.1);

    public final String prefix;
    private final double normal, rush;

    UnitType(String prefix, double normal, double rush) {
        this.prefix = prefix;
        this.normal = normal;
        this.rush = rush;
    }

    /** Multiplier on a car-based travel time; {@code rushHour} when the traffic multiplier is high. */
    public double travelFactor(boolean rushHour) { return rushHour ? rush : normal; }
}
