package com.example.dispatch.domain;

/** Hazards with their contribution to the hazard factor of the priority score. */
public enum Hazard {
    FIRE(0.40), SMOKE(0.20), TRAPPED(0.50), BLEEDING(0.40), UNCONSCIOUS(0.50), FLOODING(0.30), WEAPON(0.50);

    public final double weight;

    Hazard(double weight) { this.weight = weight; }
}
