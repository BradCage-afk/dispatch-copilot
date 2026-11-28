package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

/**
 * Kernel density estimate of incident demand by time of day. Each historical incident contributes a Gaussian
 * weight in circular hour-of-day distance; spatial smoothing happens on a demand grid (Gaussian kernel, 900 m).
 */
public final class DemandModel {
    public record Sample(GeoPoint point, int minuteOfDay) {}

    public record Cell(GeoPoint centre, double weight) {}

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private final List<Sample> history = new ArrayList<>();
    private final double hourBandwidth;
    private final double spaceBandwidthM;
    private final double cellDeg;

    public DemandModel(double hourBandwidth, double spaceBandwidthM, double cellDeg) {
        this.hourBandwidth = hourBandwidth;
        this.spaceBandwidthM = spaceBandwidthM;
        this.cellDeg = cellDeg;
    }

    public static DemandModel defaults() { return new DemandModel(1.5, 900, 0.012); }

    public synchronized void add(GeoPoint p, long epochMs) {
        history.add(new Sample(p, Instant.ofEpochMilli(epochMs).atZone(IST).toLocalTime().toSecondOfDay() / 60));
    }

    public synchronized int size() { return history.size(); }

    /** Incidents weighted by closeness of their time of day to {@code now}. */
    public synchronized List<Cell> weightedPoints(long now) {
        int m = Instant.ofEpochMilli(now).atZone(IST).toLocalTime().toSecondOfDay() / 60;
        List<Cell> out = new ArrayList<>(history.size());
        for (Sample s : history) {
            double dh = Math.abs(s.minuteOfDay() - m) / 60.0;
            dh = Math.min(dh, 24 - dh);
            double w = Math.exp(-dh * dh / (2 * hourBandwidth * hourBandwidth));
            if (w > 0.01) out.add(new Cell(s.point(), w));
        }
        return out;
    }

    /** Smoothed demand grid for the heatmap and the coverage model. Weights sum to ~1. */
    public List<Cell> grid(long now) {
        List<Cell> pts = weightedPoints(now);
        if (pts.isEmpty()) return List.of();
        double minLat = 12.84, maxLat = 13.11, minLon = 77.48, maxLon = 77.79;
        int rows = (int) Math.ceil((maxLat - minLat) / cellDeg), cols = (int) Math.ceil((maxLon - minLon) / cellDeg);
        double[][] w = new double[rows][cols];
        double two = 2 * spaceBandwidthM * spaceBandwidthM;
        int reach = (int) Math.ceil(3 * spaceBandwidthM / (cellDeg * 111_000));
        for (Cell p : pts) {
            int r0 = (int) ((p.centre().lat() - minLat) / cellDeg), c0 = (int) ((p.centre().lon() - minLon) / cellDeg);
            for (int r = Math.max(0, r0 - reach); r <= Math.min(rows - 1, r0 + reach); r++) {
                for (int c = Math.max(0, c0 - reach); c <= Math.min(cols - 1, c0 + reach); c++) {
                    GeoPoint cc = new GeoPoint(minLat + (r + 0.5) * cellDeg, minLon + (c + 0.5) * cellDeg);
                    double d = cc.distanceTo(p.centre());
                    w[r][c] += p.weight() * Math.exp(-d * d / two);
                }
            }
        }
        double total = 0;
        for (double[] row : w) for (double v : row) total += v;
        List<Cell> out = new ArrayList<>();
        for (int r = 0; r < rows; r++) for (int c = 0; c < cols; c++) {
            if (w[r][c] / total < 1e-4) continue;
            out.add(new Cell(new GeoPoint(minLat + (r + 0.5) * cellDeg, minLon + (c + 0.5) * cellDeg), w[r][c] / total));
        }
        return out;
    }
}
