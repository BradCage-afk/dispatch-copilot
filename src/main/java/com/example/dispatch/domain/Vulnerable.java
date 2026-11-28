package com.example.dispatch.domain;

public enum Vulnerable {
    CHILD(0.5), ELDERLY(0.4), PREGNANT(0.6);

    public final double weight;

    Vulnerable(double weight) { this.weight = weight; }
}
