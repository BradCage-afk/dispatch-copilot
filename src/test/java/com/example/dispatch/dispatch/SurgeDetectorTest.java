package com.example.dispatch.dispatch;

import com.example.dispatch.TestData;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.sim.SurgeCluster;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class SurgeDetectorTest {
    final SurgeDetector det = SurgeDetector.defaults();
    final Random r = new Random(5);

    List<Incident> burst(GeoPoint c, int n, double spreadM, long t0, long spanMs, long idStart) {
        List<Incident> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            GeoPoint p = c.offset(r.nextGaussian() * spreadM, r.nextGaussian() * spreadM);
            Incident i = TestData.incident(IncidentType.RESCUE, 4, p.lat(), p.lon());
            i.id = idStart + k;
            i.createdAt = t0 + (long) (r.nextDouble() * spanMs);
            out.add(i);
        }
        return out;
    }

    @Test void denseBurstIsDetectedAndScatteredNoiseIsNot() {
        GeoPoint bellandur = new GeoPoint(12.929, 77.677);
        List<Incident> all = new ArrayList<>(burst(bellandur, 6, 400, 0, 15 * 60_000, 1));
        Optional<SurgeCluster> c = det.detect(all, 20 * 60_000);
        assertTrue(c.isPresent());
        assertEquals(6, c.get().incidentIds().size());
        assertTrue(c.get().centre().distanceTo(bellandur) < 600);

        List<Incident> noise = new ArrayList<>();
        for (int k = 0; k < 12; k++) noise.addAll(burst(bellandur.offset(r.nextGaussian() * 15000, r.nextGaussian() * 15000), 1, 1, 0, 20 * 60_000, 100 + k));
        assertTrue(det.detect(noise, 20 * 60_000).isEmpty(), "city-wide scatter is not a surge");
    }

    @Test void slidingWindowForgetsOldReports() {
        List<Incident> old = burst(new GeoPoint(12.97, 77.59), 6, 300, 0, 10 * 60_000, 1);
        assertTrue(det.detect(old, 15 * 60_000).isPresent());
        assertTrue(det.detect(old, 60 * 60_000).isEmpty());
    }

    @Test void dbscanLabelsCoreBorderAndNoise() {
        List<GeoPoint> pts = new ArrayList<>();
        GeoPoint c = new GeoPoint(12.95, 77.6);
        for (int k = 0; k < 4; k++) pts.add(c.offset(k * 100, 0));
        pts.add(c.offset(20_000, 0));
        long[] t = new long[pts.size()];
        int[] label = Dbscan.cluster(pts, t, 250, 1000, 3);
        assertEquals(label[0], label[3]);
        assertTrue(label[0] >= 0);
        assertEquals(-1, label[4]);
    }
}
