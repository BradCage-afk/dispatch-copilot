package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

/**
 * DBSCAN over (space, time): two reports are neighbours when they are within {@code epsM} meters and
 * {@code epsMs} milliseconds. Returns a cluster label per point (-1 = noise).
 */
public final class Dbscan {
    private Dbscan() {}

    public static int[] cluster(List<GeoPoint> pts, long[] times, double epsM, long epsMs, int minPts) {
        int n = pts.size();
        int[] label = new int[n];
        Arrays.fill(label, Integer.MIN_VALUE);   // unvisited
        int c = 0;
        for (int i = 0; i < n; i++) {
            if (label[i] != Integer.MIN_VALUE) continue;
            List<Integer> nb = neighbours(pts, times, i, epsM, epsMs);
            if (nb.size() < minPts) { label[i] = -1; continue; }
            label[i] = c;
            Deque<Integer> queue = new ArrayDeque<>(nb);
            while (!queue.isEmpty()) {
                int j = queue.poll();
                if (label[j] == -1) label[j] = c;          // border point
                if (label[j] != Integer.MIN_VALUE) continue;
                label[j] = c;
                List<Integer> nb2 = neighbours(pts, times, j, epsM, epsMs);
                if (nb2.size() >= minPts) queue.addAll(nb2);  // core point: expand
            }
            c++;
        }
        return label;
    }

    private static List<Integer> neighbours(List<GeoPoint> pts, long[] times, int i, double epsM, long epsMs) {
        List<Integer> out = new ArrayList<>();
        for (int j = 0; j < pts.size(); j++) {
            if (Math.abs(times[i] - times[j]) <= epsMs && pts.get(i).distanceTo(pts.get(j)) <= epsM) out.add(j);
        }
        return out;
    }
}
