package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.sim.SurgeCluster;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Sliding-window spatiotemporal clustering of open incidents. A cluster with at least {@code minReports}
 * reports (counting merged duplicates) inside the window is a surge.
 */
public final class SurgeDetector {
    private final double epsM;
    private final long windowMs;
    private final int minPts;
    private final int minReports;

    public SurgeDetector(double epsM, long windowMs, int minPts, int minReports) {
        this.epsM = epsM;
        this.windowMs = windowMs;
        this.minPts = minPts;
        this.minReports = minReports;
    }

    public static SurgeDetector defaults() { return new SurgeDetector(2000, 30 * 60_000L, 3, 5); }

    public Optional<SurgeCluster> detect(Collection<Incident> incidents, long now) {
        List<Incident> recent = incidents.stream().filter(i -> now - i.createdAt <= windowMs).toList();
        if (recent.size() < minPts) return Optional.empty();
        List<GeoPoint> pts = recent.stream().map(i -> i.point).toList();
        long[] times = recent.stream().mapToLong(i -> i.createdAt).toArray();
        int[] label = Dbscan.cluster(pts, times, epsM, windowMs, minPts);
        Map<Integer, List<Incident>> groups = new HashMap<>();
        for (int k = 0; k < label.length; k++) if (label[k] >= 0) groups.computeIfAbsent(label[k], x -> new ArrayList<>()).add(recent.get(k));
        List<Incident> best = null;
        int bestReports = 0;
        for (List<Incident> g : groups.values()) {
            int reports = g.stream().mapToInt(i -> i.reportCount).sum();
            if (reports > bestReports) { bestReports = reports; best = g; }
        }
        if (best == null || bestReports < minReports) return Optional.empty();
        double lat = best.stream().mapToDouble(i -> i.point.lat()).average().orElse(0);
        double lon = best.stream().mapToDouble(i -> i.point.lon()).average().orElse(0);
        GeoPoint c = new GeoPoint(lat, lon);
        double r = best.stream().mapToDouble(i -> c.distanceTo(i.point)).max().orElse(0);
        long first = best.stream().mapToLong(i -> i.id).min().orElse(0);
        String area = best.stream().map(i -> i.locationName == null ? "" : i.locationName.replaceFirst("^(Near|Opposite|Behind|Next to) ", ""))
                .collect(java.util.stream.Collectors.groupingBy(s -> s, java.util.stream.Collectors.counting()))
                .entrySet().stream().max(Map.Entry.comparingByValue()).map(Map.Entry::getKey).orElse("cluster");
        List<Long> ids = best.stream().map(i -> i.id).sorted().toList();
        return Optional.of(new SurgeCluster("S-" + first, ids, c, Math.max(300, r), ConvexHull.of(pts(best)), area, now));
    }

    private static List<GeoPoint> pts(List<Incident> g) { return g.stream().map(i -> i.point).toList(); }
}
