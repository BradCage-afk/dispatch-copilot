package com.example.dispatch.web;

import com.example.dispatch.dispatch.Pick;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.geo.Route;
import com.example.dispatch.sim.SimulationEngine;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** JSON shapes sent to the browser. */
final class Dtos {
    private Dtos() {}

    static Map<String, Object> incident(Incident i, SimulationEngine e) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", i.id);
        m.put("type", i.type);
        m.put("severity", i.severity);
        m.put("people", i.people);
        m.put("hazards", i.hazards);
        m.put("vulnerable", i.vulnerable);
        m.put("summary", i.summary);
        m.put("locationPhrase", i.locationPhrase);
        m.put("locationName", i.locationName);
        m.put("placeId", i.placeId);
        m.put("lat", i.point.lat());
        m.put("lon", i.point.lon());
        m.put("locConfidence", i.locConfidence);
        m.put("uncertaintyM", i.uncertaintyM);
        m.put("priorityScore", i.priorityScore);
        m.put("priorityLabel", i.priorityLabel);
        m.put("factors", i.factors);
        m.put("status", i.status);
        m.put("language", i.language);
        m.put("extractor", i.extractor);
        m.put("reportCount", i.reportCount);
        m.put("surgeCluster", i.surgeCluster);
        m.put("requeued", i.requeued);
        m.put("createdAt", i.createdAt);
        m.put("assignedAt", i.assignedAt);
        m.put("firstArrivalAt", i.firstArrivalAt);
        m.put("resolvedAt", i.resolvedAt);
        if (e != null && i.open()) {
            m.put("units", e.assignedUnits(i.id));
            m.put("pending", e.pendingTypes(i.id));
            List<Pick> rec = e.recommendations().get(i.id);
            if (rec != null) m.put("recommended", rec);
        }
        return m;
    }

    static Map<String, Object> unit(Unit u, Route r, Long arriveAt) { return unit(u, r, arriveAt, null); }

    /** {@code legStart} + {@code arriveAt} + {@code route} let the browser move the unit smoothly along the road. */
    static Map<String, Object> unit(Unit u, Route r, Long arriveAt, Long legStart) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", u.id);
        m.put("type", u.type);
        m.put("status", u.status);
        m.put("lat", u.position.lat());
        m.put("lon", u.position.lon());
        m.put("homeName", u.homeName);
        m.put("homeLat", u.home.lat());
        m.put("homeLon", u.home.lon());
        if (u.post != null) { m.put("postLat", u.post.lat()); m.put("postLon", u.post.lon()); }
        m.put("mutualAid", u.mutualAid);
        m.put("incidentId", u.incidentId);
        m.put("statusSince", u.statusSince);
        if (r != null) {
            m.put("route", polyline(r.polyline()));
            m.put("routeSource", r.source());
            m.put("routeEtaS", Math.round(r.etaS()));
        }
        if (arriveAt != null) m.put("arriveAt", arriveAt);
        if (legStart != null) m.put("legStart", legStart);
        return m;
    }

    static Map<String, Object> unitWithRoute(Unit u, SimulationEngine e) {
        return unit(u, e.routeOf(u.id), e.arrivalOf(u.id), e.legStartOf(u.id));
    }

    /** Positions only (the per-tick movement stream). */
    static Map<String, Object> position(Unit u) {
        return Map.of("id", u.id, "lat", round(u.position.lat()), "lon", round(u.position.lon()), "status", u.status);
    }

    static List<double[]> polyline(List<GeoPoint> pts) {
        return pts.stream().map(p -> new double[]{round(p.lat()), round(p.lon())}).toList();
    }

    static double round(double v) { return Math.round(v * 1e5) / 1e5; }

    static Map<String, Object> state(SimulationEngine.State s) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("now", s.now());
        m.put("speed", s.speed());
        m.put("paused", s.paused());
        m.put("traffic", s.trafficLabel());
        m.put("openIncidents", s.openIncidents());
        m.put("unitsAvailable", s.unitsAvailable());
        m.put("unitsTotal", s.unitsTotal());
        m.put("surgeMode", s.surgeMode());
        return m;
    }
}
