package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Unit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Highest priority first; each need gets the free unit with the lowest road ETA. */
public final class PriorityGreedyStrategy implements AssignmentStrategy {
    @Override public String name() { return "priority-greedy"; }

    @Override
    public List<Pick> assign(List<Need> needs, List<Unit> free, EtaFunction eta) {
        List<Need> order = new ArrayList<>(needs);
        order.sort(Comparator.comparingDouble(Need::priority).reversed().thenComparingLong(Need::createdAt));
        Set<String> used = new HashSet<>();
        List<Pick> out = new ArrayList<>();
        for (Need n : order) {
            Unit best = null;
            double bestT = Double.MAX_VALUE;
            for (Unit u : free) {
                if (u.type != n.type() || used.contains(u.id)) continue;
                double t = eta.etaSeconds(u.position, n.point());
                if (t < bestT) { bestT = t; best = u; }
            }
            if (best != null) {
                used.add(best.id);
                out.add(new Pick(n.incidentId(), best.id, bestT));
            }
        }
        return out;
    }
}
