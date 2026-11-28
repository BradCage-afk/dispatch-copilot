package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;

import java.util.ArrayList;
import java.util.List;

/**
 * Optimal batch assignment per unit type. Serving need i with unit j earns utility
 * w_i * (HORIZON - eta_ij), with w_i = 1 + priority_i / 20, so the solver trades priority against travel time.
 * Maximizing total utility = minimizing (MAX - utility). Dummy columns (utility 0) let a need stay unserved
 * when units are scarce, so scarce units go where they earn the most.
 */
public final class HungarianBatchStrategy implements AssignmentStrategy {
    static final double HORIZON_S = 3600;


    @Override public String name() { return "hungarian-batch"; }

    @Override
    public List<Pick> assign(List<Need> needs, List<Unit> free, EtaFunction eta) {
        List<Pick> out = new ArrayList<>();
        for (UnitType type : UnitType.values()) {
            List<Need> rows = needs.stream().filter(n -> n.type() == type).toList();
            List<Unit> cols = free.stream().filter(u -> u.type == type).toList();
            if (rows.isEmpty() || cols.isEmpty()) continue;
            int n = rows.size(), m = cols.size();
            double[][] eta2 = new double[n][m];
            double[][] util = new double[n][m];
            double max = 0;
            for (int i = 0; i < n; i++) {
                double w = weight(rows.get(i).priority());
                for (int j = 0; j < m; j++) {
                    eta2[i][j] = eta.etaSeconds(cols.get(j).position, rows.get(i).point());
                    util[i][j] = Math.max(0, w * (HORIZON_S - eta2[i][j]));
                    max = Math.max(max, util[i][j]);
                }
            }
            // n rows, m real columns + n dummy columns (so rows <= columns always holds).
            double[][] cost = new double[n][m + n];
            for (int i = 0; i < n; i++) {
                for (int j = 0; j < m; j++) cost[i][j] = max - util[i][j];
                for (int j = m; j < m + n; j++) cost[i][j] = max;   // utility 0: leave unserved this tick
            }
            int[] a = Hungarian.solve(cost);
            for (int i = 0; i < n; i++) {
                int j = a[i];
                if (j < m && util[i][j] > 0) out.add(new Pick(rows.get(i).incidentId(), cols.get(j).id, eta2[i][j]));
            }
        }
        return out;
    }

    static double weight(double priority) { return 1 + priority / 20.0; }
}
