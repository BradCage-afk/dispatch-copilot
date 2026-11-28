package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.PriorityQueue;

/** A* (time-based, admissible straight-line heuristic) over the bundled road graph. Works offline. */
public final class GraphRoutingService implements RoutingService {
    /** Speed used for the off-graph legs from a point to its nearest node. */
    static final double CONNECTOR_MPS = 15 / 3.6;
    private static final double MAX_MPS = 55 / 3.6;

    private final RoadGraph g;
    private final TrafficModel traffic;

    public GraphRoutingService(RoadGraph g, TrafficModel traffic) { this.g = g; this.traffic = traffic; }

    @Override public String name() { return "graph"; }

    public RoadGraph graph() { return g; }

    @Override
    public Route route(GeoPoint from, GeoPoint to, long simTimeMs) {
        int s = g.nearest(from), t = g.nearest(to);
        double mult = traffic.multiplier(simTimeMs);
        int n = g.size();
        double[] dist = new double[n];
        int[] prevEdge = new int[n], prevNode = new int[n];
        Arrays.fill(dist, Double.MAX_VALUE);
        Arrays.fill(prevEdge, -1);
        dist[s] = 0;
        GeoPoint target = g.point(t);
        PriorityQueue<double[]> pq = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
        pq.add(new double[]{h(s, target), s});
        boolean[] done = new boolean[n];
        while (!pq.isEmpty()) {
            int u = (int) pq.poll()[1];
            if (done[u]) continue;
            done[u] = true;
            if (u == t) break;
            for (int k = g.adjStart[u]; k < g.adjStart[u + 1]; k++) {
                int v = g.adjTo[k], e = g.adjEdge[k];
                double nd = dist[u] + g.edgeTime[e];
                if (nd < dist[v]) {
                    dist[v] = nd; prevEdge[v] = e; prevNode[v] = u;
                    pq.add(new double[]{nd + h(v, target), v});
                }
            }
        }
        if (dist[t] == Double.MAX_VALUE) throw new IllegalStateException("no path");
        List<GeoPoint> pts = new ArrayList<>();
        List<int[]> steps = new ArrayList<>();
        for (int v = t; v != s; v = prevNode[v]) steps.add(new int[]{prevNode[v], prevEdge[v], v});
        Collections.reverse(steps);
        double len = 0;
        pts.add(from);
        pts.add(g.point(s));
        for (int[] st : steps) {
            pts.addAll(g.edgePoints(st[1], st[0]));
            pts.add(g.point(st[2]));
            len += g.edgeLen[st[1]];
        }
        pts.add(to);
        double c1 = from.distanceTo(g.point(s)), c2 = to.distanceTo(g.point(t));
        double eta = (dist[t] + (c1 + c2) / CONNECTOR_MPS) * mult;
        return new Route(pts, len + c1 + c2, eta, name());
    }

    private double h(int node, GeoPoint target) {
        return g.point(node).distanceTo(target) / MAX_MPS;
    }
}
