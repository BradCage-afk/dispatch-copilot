package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class RoutingTest {
    static final RoadGraph G = RoadGraph.loadBundled();
    final TrafficModel traffic = new TrafficModel();
    final GeoPoint silkBoard = new GeoPoint(12.9175, 77.6228), majestic = new GeoPoint(12.9767, 77.5713);
    final long noon = ZonedDateTime.of(2026, 11, 28, 13, 0, 0, 0, TrafficModel.IST).toInstant().toEpochMilli();
    final long rush = ZonedDateTime.of(2026, 11, 28, 18, 0, 0, 0, TrafficModel.IST).toInstant().toEpochMilli();
    final long night = ZonedDateTime.of(2026, 11, 28, 2, 0, 0, 0, TrafficModel.IST).toInstant().toEpochMilli();

    @Test void graphRouteIsPlausible() {
        Route r = new GraphRoutingService(G, traffic).route(silkBoard, majestic, noon);
        double straight = silkBoard.distanceTo(majestic);
        assertTrue(r.distanceM() > straight && r.distanceM() < 2.2 * straight, "road distance " + r.distanceM());
        assertTrue(r.etaS() > 600 && r.etaS() < 3600, "eta " + r.etaS());
        assertTrue(r.polyline().size() > 5);
        assertEquals(silkBoard, r.polyline().get(0));
        assertEquals(majestic, r.pointAt(1.0));
    }

    @Test void trafficMultiplierOrdersTimesOfDay() {
        GraphRoutingService gr = new GraphRoutingService(G, traffic);
        double n = gr.route(silkBoard, majestic, night).etaS(), d = gr.route(silkBoard, majestic, noon).etaS(),
                r = gr.route(silkBoard, majestic, rush).etaS();
        assertTrue(n < d && d < r);
        assertEquals("Rush hour", traffic.label(rush));
    }

    @Test void fallsBackFromDeadOsrmToGraphThenHaversine() {
        OsrmRoutingService dead = new OsrmRoutingService("http://127.0.0.1:9", traffic, Duration.ofMillis(200));
        FallbackRoutingService chain = new FallbackRoutingService(List.of(dead, new GraphRoutingService(G, traffic),
                new HaversineRoutingService(traffic)));
        assertEquals("graph", chain.route(silkBoard, majestic, noon).source());
        assertFalse(dead.healthy(), "failed OSRM backs off");
        RoutingService broken = new RoutingService() {
            public String name() { return "broken"; }
            public Route route(GeoPoint a, GeoPoint b, long t) { throw new IllegalStateException("no graph"); }
        };
        FallbackRoutingService last = new FallbackRoutingService(List.of(broken, new HaversineRoutingService(traffic)));
        Route h = last.route(silkBoard, majestic, noon);
        assertEquals("haversine", h.source());
        assertEquals(2, h.polyline().size());
    }

    @Test void oracleAgreesWithAStar() {
        TravelTimeOracle o = new TravelTimeOracle(G, traffic);
        double a = new GraphRoutingService(G, traffic).route(silkBoard, majestic, noon).etaS();
        assertEquals(a, o.etaSeconds(silkBoard, majestic, noon), a * 0.01);
    }
}
