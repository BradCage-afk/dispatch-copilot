package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.dispatch.DemandModel;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** Map data: offline basemap and the demand / coverage heatmap. */
@RestController
@RequestMapping("/api")
public class MapController {
    private final DispatchSystem sys;
    private volatile List<double[][]> basemap;

    public MapController(DispatchSystem sys) { this.sys = sys; }

    @GetMapping("/basemap")
    public ResponseEntity<List<double[][]>> basemap() {
        if (basemap == null) basemap = sys.graph.lines();
        return ResponseEntity.ok().cacheControl(CacheControl.maxAge(1, TimeUnit.DAYS)).body(basemap);
    }

    /** Demand KDE for the current simulated hour, ambulance standby posts, and the share of demand covered. */
    @GetMapping("/coverage")
    public Map<String, Object> coverage() {
        long now = sys.engine.now();
        List<Map<String, Object>> cells = new ArrayList<>();
        for (DemandModel.Cell c : sys.demand.grid(now)) {
            cells.add(Map.of("lat", Dtos.round(c.centre().lat()), "lon", Dtos.round(c.centre().lon()), "weight", c.weight()));
        }
        List<Map<String, Object>> posts = new ArrayList<>();
        for (Unit u : sys.engine.units()) {
            if (u.type != UnitType.AMBULANCE || u.mutualAid) continue;
            var p = u.base();
            posts.add(Map.of("unit", u.id, "lat", p.lat(), "lon", p.lon()));
        }
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("hourLabel", sys.traffic.label(now));
        m.put("cells", cells);
        m.put("posts", posts);
        m.put("coverage", sys.prepositioner.lastPlan().get("coverage"));
        m.put("coverSeconds", sys.prepositioner.coverSeconds());
        m.put("historySize", sys.demand.size());
        return m;
    }
}
