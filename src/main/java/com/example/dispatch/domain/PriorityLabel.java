package com.example.dispatch.domain;

public enum PriorityLabel {
    CRITICAL(70), HIGH(50), MEDIUM(30), LOW(0);

    public final double threshold;

    PriorityLabel(double threshold) { this.threshold = threshold; }

    public static PriorityLabel of(double score) {
        for (PriorityLabel l : values()) if (score >= l.threshold) return l;
        return LOW;
    }
}
