package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Unit;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Naive baseline: first come, first served; each need gets the closest free unit by straight-line distance. */
public final class NearestFreeStrategy implements AssignmentStrategy {
    @Override public String name() { return "nearest-free"; }

    @Override
    public List<Pick> assign(List<Need> needs, List<Unit> free, EtaFunction eta) {
        List<Need> order = new ArrayList<>(needs);
        order.sort(Comparator.comparingLong(Need::createdAt).thenComparingLong(Need::incidentId));
        Set<String> used = new HashSet<>();
        List<Pick> out = new ArrayList<>();
        for (Need n : order) {
            Unit best = null;
            double bestD = Double.MAX_VALUE;
            for (Unit u : free) {
                if (u.type != n.type() || used.contains(u.id)) continue;
                double d = u.position.distanceTo(n.point());
                if (d < bestD) { bestD = d; best = u; }
            }
            if (best != null) {
                used.add(best.id);
                out.add(new Pick(n.incidentId(), best.id, eta.etaSeconds(best.position, n.point())));
            }
        }
        return out;
    }
}
