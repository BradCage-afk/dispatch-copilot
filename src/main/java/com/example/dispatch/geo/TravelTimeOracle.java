package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Fast many-to-many travel times for the assignment strategies: one full Dijkstra per source node, cached (LRU).
 * Returns seconds with the traffic multiplier applied. Thread-safe.
 */
public final class TravelTimeOracle {
    private final RoadGraph g;
    private final TrafficModel traffic;
    private final Map<Integer, float[]> cache;
    private final Map<GeoPoint, Integer> nodes = new LinkedHashMap<>(1024, 0.75f, true) {
        @Override protected boolean removeEldestEntry(Map.Entry<GeoPoint, Integer> e) { return size() > 50_000; }
    };

    public TravelTimeOracle(RoadGraph g, TrafficModel traffic) {
        this.g = g;
        this.traffic = traffic;
        this.cache = new LinkedHashMap<>(256, 0.75f, true) {
            @Override protected boolean removeEldestEntry(Map.Entry<Integer, float[]> e) { return size() > 600; }
        };
    }

    public double etaSeconds(GeoPoint from, GeoPoint to, long simTimeMs) {
        int s = node(from), t = node(to);
        float[] d = tree(s);
        double c = (from.distanceTo(g.point(s)) + to.distanceTo(g.point(t))) / GraphRoutingService.CONNECTOR_MPS;
        double base = d[t] == Float.MAX_VALUE ? from.distanceTo(to) * 1.4 / (20 / 3.6) : d[t];
        return (base + c) * traffic.multiplier(simTimeMs);
    }

    public int node(GeoPoint p) {
        synchronized (nodes) {
            Integer n = nodes.get(p);
            if (n != null) return n;
        }
        int n = g.nearest(p);
        synchronized (nodes) { nodes.put(p, n); }
        return n;
    }

    private float[] tree(int s) {
        synchronized (cache) {
            float[] d = cache.get(s);
            if (d != null) return d;
        }
        float[] d = dijkstra(s);
        synchronized (cache) { cache.put(s, d); }
        return d;
    }

    private float[] dijkstra(int s) {
        int n = g.size();
        float[] dist = new float[n];
        Arrays.fill(dist, Float.MAX_VALUE);
        dist[s] = 0;
        PriorityQueue<long[]> pq = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        pq.add(new long[]{0, s});
        boolean[] done = new boolean[n];
        while (!pq.isEmpty()) {
            long[] top = pq.poll();
            int u = (int) top[1];
            if (done[u]) continue;
            done[u] = true;
            for (int k = g.adjStart[u]; k < g.adjStart[u + 1]; k++) {
                int v = g.adjTo[k];
                float nd = (float) (dist[u] + g.edgeTime[g.adjEdge[k]]);
                if (nd < dist[v]) { dist[v] = nd; pq.add(new long[]{(long) (nd * 1000), v}); }
            }
        }
        return dist;
    }
}
