package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;
import com.example.dispatch.geo.RoadGraph;
import com.example.dispatch.geo.TrafficModel;
import com.example.dispatch.geo.TravelTimeOracle;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.*;

class PrepositionerTest {
    @Test
    void postsMoveTowardDemandAndCoverMoreThanStations() {
        RoadGraph g = RoadGraph.loadBundled();
        TravelTimeOracle oracle = new TravelTimeOracle(g, new TrafficModel());
        DemandModel demand = DemandModel.defaults();
        GeoPoint whitefield = new GeoPoint(12.9696, 77.7497), hsr = new GeoPoint(12.9116, 77.6389);
        Random r = new Random(3);
        long t = 1_795_869_000_000L;
        for (int k = 0; k < 300; k++) {
            GeoPoint c = k % 2 == 0 ? whitefield : hsr;
            demand.add(c.offset(r.nextGaussian() * 500, r.nextGaussian() * 500), t);
        }
        List<GeoPoint> sites = List.of(new GeoPoint(12.9716, 77.5946), new GeoPoint(12.9698, 77.7500), new GeoPoint(12.9121, 77.6446),
                new GeoPoint(13.0358, 77.5970), new GeoPoint(12.9250, 77.5938));
        CoveragePrepositioner p = new CoveragePrepositioner(demand, sites, oracle, 480);
        List<Unit> idle = List.of(new Unit("A", UnitType.AMBULANCE, "x", new GeoPoint(12.9716, 77.5946)),
                new Unit("B", UnitType.AMBULANCE, "x", new GeoPoint(13.0358, 77.5970)));
        Map<String, GeoPoint> posts = p.place(idle, t);
        assertEquals(2, posts.size());
        for (GeoPoint post : posts.values()) {
            assertTrue(post.distanceTo(whitefield) < 1500 || post.distanceTo(hsr) < 1500, "post near a demand cluster: " + post);
        }
        assertNotEquals(posts.get("A"), posts.get("B"));
        double stations = p.coverageOf(idle.stream().map(u -> u.position).toList(), t);
        double optimized = (double) p.lastPlan().get("coverage");
        System.out.printf("coverage at stations %.3f -> at chosen posts %.3f%n", stations, optimized);
        assertTrue(optimized > stations + 0.2, "posts must cover clearly more demand than the stations");
    }
}
