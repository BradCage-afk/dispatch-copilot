package com.example.dispatch.sim;

/** Tunables of the dispatch engine. */
public record EngineConfig(
        boolean autoApprove,
        boolean preemption,
        double preemptMargin,
        double dedupRadiusM,
        long dedupWindowMs,
        boolean prepositioning,
        long repositionEveryMs,
        boolean surgeDetection,
        int mutualAidUnits,
        long mutualAidDelayMs,
        long snapshotEveryMs,
        long seed) {

    public static EngineConfig defaults() {
        return new EngineConfig(true, true, 25, 300, 20 * 60_000L, true, 15 * 60_000L, true, 3, 5 * 60_000L,
                60_000L, 42L);
    }

    public EngineConfig withPrepositioning(boolean on) {
        return new EngineConfig(autoApprove, preemption, preemptMargin, dedupRadiusM, dedupWindowMs, on,
                repositionEveryMs, surgeDetection, mutualAidUnits, mutualAidDelayMs, snapshotEveryMs, seed);
    }

    public EngineConfig withAutoApprove(boolean on) {
        return new EngineConfig(on, preemption, preemptMargin, dedupRadiusM, dedupWindowMs, prepositioning,
                repositionEveryMs, surgeDetection, mutualAidUnits, mutualAidDelayMs, snapshotEveryMs, seed);
    }

    public EngineConfig withSurge(boolean on) {
        return new EngineConfig(autoApprove, preemption, preemptMargin, dedupRadiusM, dedupWindowMs, prepositioning,
                repositionEveryMs, on, mutualAidUnits, mutualAidDelayMs, snapshotEveryMs, seed);
    }

    public EngineConfig withPreemption(boolean on) {
        return new EngineConfig(autoApprove, on, preemptMargin, dedupRadiusM, dedupWindowMs, prepositioning,
                repositionEveryMs, surgeDetection, mutualAidUnits, mutualAidDelayMs, snapshotEveryMs, seed);
    }
}
