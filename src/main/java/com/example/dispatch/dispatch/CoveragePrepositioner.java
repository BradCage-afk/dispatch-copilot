package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.TravelTimeOracle;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Maximal-coverage placement of idle ambulances: choose p standby posts (p = idle units) among candidate sites so
 * that the most expected demand lies within the coverage time. Greedy construction, then 1-swap local search, with
 * total weighted travel time (p-median) as the tie-break. Units are then matched to posts with the Hungarian
 * algorithm to minimize total repositioning time.
 */
public final class CoveragePrepositioner implements Prepositioner {
    private final DemandModel demand;
    private final List<GeoPoint> sites;
    private final TravelTimeOracle oracle;
    private final double coverS;
    private volatile Map<String, Object> lastPlan = Map.of();

    public CoveragePrepositioner(DemandModel demand, List<GeoPoint> sites, TravelTimeOracle oracle, double coverS) {
        this.demand = demand;
        this.sites = sites;
        this.oracle = oracle;
        this.coverS = coverS;
    }

    @Override
    public Map<String, GeoPoint> place(List<Unit> idle, long now) {
        List<DemandModel.Cell> cells = demand.grid(now);
        int p = idle.size();
        if (cells.isEmpty() || p == 0) return Map.of();
        int s = sites.size(), d = cells.size();
        double[][] t = new double[s][d];
        for (int a = 0; a < s; a++) for (int b = 0; b < d; b++) t[a][b] = oracle.etaSeconds(sites.get(a), cells.get(b).centre(), now);

        List<Integer> chosen = new ArrayList<>();
        Set<Integer> chosenSet = new HashSet<>();
        for (int k = 0; k < Math.min(p, s); k++) {          // greedy
            int best = -1;
            double bestVal = -1;
            for (int a = 0; a < s; a++) {
                if (chosenSet.contains(a)) continue;
                chosen.add(a);
                double v = value(chosen, t, cells);
                chosen.remove(chosen.size() - 1);
                if (v > bestVal) { bestVal = v; best = a; }
            }
            chosen.add(best);
            chosenSet.add(best);
        }
        boolean improved = true;
        int rounds = 0;
        while (improved && rounds++ < 20) {                 // 1-swap local search
            improved = false;
            double cur = value(chosen, t, cells);
            for (int k = 0; k < chosen.size() && !improved; k++) {
                for (int a = 0; a < s && !improved; a++) {
                    if (chosenSet.contains(a)) continue;
                    int old = chosen.get(k);
                    chosen.set(k, a);
                    double v = value(chosen, t, cells);
                    if (v > cur + 1e-9) {
                        chosenSet.remove(old); chosenSet.add(a); improved = true;
                    } else chosen.set(k, old);
                }
            }
        }
        double[][] cost = new double[p][Math.max(p, chosen.size())];
        for (int i = 0; i < p; i++) for (int j = 0; j < cost[0].length; j++) {
            cost[i][j] = j < chosen.size() ? oracle.etaSeconds(idle.get(i).position, sites.get(chosen.get(j)), now) : 1e9;
        }
        int[] a = Hungarian.solve(cost);
        Map<String, GeoPoint> out = new HashMap<>();
        List<GeoPoint> posts = new ArrayList<>();
        for (int i = 0; i < p; i++) {
            if (a[i] < chosen.size()) {
                GeoPoint g = sites.get(chosen.get(a[i]));
                out.put(idle.get(i).id, g);
                posts.add(g);
            }
        }
        lastPlan = Map.of("posts", posts, "coverage", coverage(chosen, t, cells), "at", now);
        return out;
    }

    /** Covered demand, plus a tiny p-median term so equal coverage prefers shorter average travel. */
    private double value(List<Integer> chosen, double[][] t, List<DemandModel.Cell> cells) {
        double cov = 0, med = 0;
        for (int b = 0; b < cells.size(); b++) {
            double best = Double.MAX_VALUE;
            for (int a : chosen) best = Math.min(best, t[a][b]);
            if (best <= coverS) cov += cells.get(b).weight();
            med += cells.get(b).weight() * best;
        }
        return cov - med * 1e-7;
    }

    private double coverage(List<Integer> chosen, double[][] t, List<DemandModel.Cell> cells) {
        double cov = 0;
        for (int b = 0; b < cells.size(); b++) {
            for (int a : chosen) if (t[a][b] <= coverS) { cov += cells.get(b).weight(); break; }
        }
        return cov;
    }

    /** Share of current expected demand within the coverage time of any of the given points. */
    public double coverageOf(List<GeoPoint> points, long now) {
        List<DemandModel.Cell> cells = demand.grid(now);
        double cov = 0;
        for (DemandModel.Cell c : cells) {
            for (GeoPoint p : points) if (oracle.etaSeconds(p, c.centre(), now) <= coverS) { cov += c.weight(); break; }
        }
        return cov;
    }

    public Map<String, Object> lastPlan() { return lastPlan; }

    public DemandModel demand() { return demand; }

    public double coverSeconds() { return coverS; }
}
