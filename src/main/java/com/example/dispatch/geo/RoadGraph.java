package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Simplified undirected road graph of central Bengaluru (from OpenStreetMap, built by tools/build_road_graph.py),
 * stored in compressed adjacency arrays. Edge cost is free-flow travel time in seconds.
 */
public final class RoadGraph {
    final double[] lat, lon;
    final int[] adjStart, adjTo, adjEdge;
    final double[] edgeLen, edgeTime;
    final List<double[][]> edgeGeo;    // intermediate points, ordered from the lower node id to the higher
    final int[] edgeA;
    private final Map<Long, int[]> grid = new HashMap<>();
    private static final double CELL = 0.01;

    private RoadGraph(double[] lat, double[] lon, int[][] edges, double[] len, double[] speed, List<double[][]> geo) {
        this.lat = lat; this.lon = lon;
        int n = lat.length, m = edges.length;
        edgeLen = len; edgeGeo = geo; edgeA = new int[m];
        edgeTime = new double[m];
        int[] deg = new int[n];
        for (int e = 0; e < m; e++) {
            deg[edges[e][0]]++; deg[edges[e][1]]++;
            edgeA[e] = edges[e][0];
            edgeTime[e] = len[e] / (speed[e] / 3.6);
        }
        adjStart = new int[n + 1];
        for (int i = 0; i < n; i++) adjStart[i + 1] = adjStart[i] + deg[i];
        adjTo = new int[2 * m]; adjEdge = new int[2 * m];
        int[] fill = Arrays.copyOf(adjStart, n);
        for (int e = 0; e < m; e++) {
            int a = edges[e][0], b = edges[e][1];
            adjTo[fill[a]] = b; adjEdge[fill[a]++] = e;
            adjTo[fill[b]] = a; adjEdge[fill[b]++] = e;
        }
        Map<Long, List<Integer>> tmp = new HashMap<>();
        for (int i = 0; i < n; i++) tmp.computeIfAbsent(cell(lat[i], lon[i]), k -> new ArrayList<>()).add(i);
        tmp.forEach((k, v) -> grid.put(k, v.stream().mapToInt(Integer::intValue).toArray()));
    }

    public static RoadGraph loadBundled() {
        try (InputStream in = RoadGraph.class.getResourceAsStream("/data/road_graph.json")) {
            JsonNode root = new ObjectMapper().readTree(in);
            JsonNode nodes = root.get("nodes"), edges = root.get("edges");
            double[] la = new double[nodes.size()], lo = new double[nodes.size()];
            for (int i = 0; i < nodes.size(); i++) { la[i] = nodes.get(i).get(0).asDouble(); lo[i] = nodes.get(i).get(1).asDouble(); }
            int m = edges.size();
            int[][] ed = new int[m][2];
            double[] len = new double[m], sp = new double[m];
            List<double[][]> geo = new ArrayList<>(m);
            for (int e = 0; e < m; e++) {
                JsonNode x = edges.get(e);
                ed[e][0] = x.get(0).asInt(); ed[e][1] = x.get(1).asInt();
                len[e] = Math.max(1, x.get(2).asDouble()); sp[e] = x.get(3).asDouble();
                JsonNode g = x.get(4);
                double[][] pts = new double[g.size()][];
                for (int k = 0; k < g.size(); k++) pts[k] = new double[]{g.get(k).get(0).asDouble(), g.get(k).get(1).asDouble()};
                geo.add(pts);
            }
            return new RoadGraph(la, lo, ed, len, sp, geo);
        } catch (IOException e) {
            throw new IllegalStateException("cannot read road graph", e);
        }
    }

    private static long cell(double la, double lo) {
        return ((long) Math.floor(la / CELL)) * 100_000L + (long) Math.floor(lo / CELL);
    }

    public int size() { return lat.length; }

    public GeoPoint point(int node) { return new GeoPoint(lat[node], lon[node]); }

    /** Nearest graph node, searching outward ring by ring over a 0.01 degree grid. */
    public int nearest(GeoPoint p) {
        long cy = (long) Math.floor(p.lat() / CELL), cx = (long) Math.floor(p.lon() / CELL);
        int best = -1;
        double bestD = Double.MAX_VALUE;
        for (int r = 0; r <= 30; r++) {
            for (long y = cy - r; y <= cy + r; y++) {
                for (long x = cx - r; x <= cx + r; x++) {
                    if (Math.max(Math.abs(y - cy), Math.abs(x - cx)) != r) continue;
                    int[] ids = grid.get(y * 100_000L + x);
                    if (ids == null) continue;
                    for (int i : ids) {
                        double d = sq(lat[i] - p.lat()) + sq((lon[i] - p.lon()) * 0.974);
                        if (d < bestD) { bestD = d; best = i; }
                    }
                }
            }
            if (best >= 0 && r >= 1) break;
        }
        return best;
    }

    /** Every edge as a polyline (for the offline basemap). */
    public List<double[][]> lines() {
        List<double[][]> out = new ArrayList<>(edgeGeo.size());
        for (int e = 0; e < edgeGeo.size(); e++) {
            int a = edgeA[e], b = -1;
            for (int k = adjStart[a]; k < adjStart[a + 1]; k++) if (adjEdge[k] == e) { b = adjTo[k]; break; }
            double[][] g = edgeGeo.get(e);
            double[][] pts = new double[g.length + 2][];
            pts[0] = new double[]{lat[a], lon[a]};
            System.arraycopy(g, 0, pts, 1, g.length);
            pts[pts.length - 1] = new double[]{lat[b], lon[b]};
            out.add(pts);
        }
        return out;
    }

    private static double sq(double v) { return v * v; }

    /** Geometry of edge e walked from node {@code from}. */
    List<GeoPoint> edgePoints(int e, int from) {
        double[][] g = edgeGeo.get(e);
        List<GeoPoint> pts = new ArrayList<>(g.length);
        if (edgeA[e] == from) for (double[] p : g) pts.add(new GeoPoint(p[0], p[1]));
        else for (int k = g.length - 1; k >= 0; k--) pts.add(new GeoPoint(g[k][0], g[k][1]));
        return pts;
    }
}
