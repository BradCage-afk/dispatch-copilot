package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Unit;

import java.util.List;

/** Chooses units for unfilled needs. Must never return the same unit twice. */
public interface AssignmentStrategy {
    String name();

    List<Pick> assign(List<Need> needs, List<Unit> free, EtaFunction eta);

    static AssignmentStrategy byName(String name) {
        return switch (name.toLowerCase().replace("_", "-")) {
            case "nearest", "nearest-free" -> new NearestFreeStrategy();
            case "greedy", "priority-greedy" -> new PriorityGreedyStrategy();
            case "hungarian", "hungarian-batch" -> new HungarianBatchStrategy();
            default -> throw new IllegalArgumentException("unknown strategy " + name);
        };
    }
}
