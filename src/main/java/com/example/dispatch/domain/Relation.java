package com.example.dispatch.domain;

/** Spatial relation of the incident to a named anchor ("near X", "opposite X"). */
public enum Relation {
    AT(0), NEAR(150), OPPOSITE(60), BEHIND(120), NEXT_TO(50);

    /** Typical distance in meters between the anchor and the incident. */
    public final int offsetM;

    Relation(int offsetM) { this.offsetM = offsetM; }
}
