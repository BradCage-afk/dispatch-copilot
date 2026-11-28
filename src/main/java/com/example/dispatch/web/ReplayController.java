package com.example.dispatch.web;

import com.example.dispatch.DispatchSystem;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentEvent;
import com.example.dispatch.persistence.Snapshot;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Time-machine replay: everything needed to rebuild a past period from incident_events and unit_snapshots. */
@RestController
@RequestMapping("/api/replay")
public class ReplayController {
    static final long MAX_WINDOW_MS = 12 * 3_600_000L;
    private final DispatchSystem sys;

    public ReplayController(DispatchSystem sys) { this.sys = sys; }

    @GetMapping("/range")
    public Map<String, Object> range() {
        long[] r = sys.daos.tx().read(c -> sys.daos.events().timeRange(c));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("now", sys.engine.now());
        if (r.length == 2) { m.put("from", r[0]); m.put("to", Math.max(r[1], sys.engine.now())); }
        return m;
    }

    @GetMapping
    public Map<String, Object> replay(@RequestParam long from, @RequestParam long to) {
        if (to <= from) throw new ApiException(HttpStatus.BAD_REQUEST, "to must be after from");
        if (to - from > MAX_WINDOW_MS) from = to - MAX_WINDOW_MS;
        long f = from;
        List<IncidentEvent> events = sys.daos.tx().read(c -> sys.daos.events().findBetween(c, f, to));
        List<Snapshot> snaps = sys.daos.tx().read(c -> sys.daos.snapshots().findBetween(c, f - 120_000, to + 120_000));
        List<Incident> incidents = sys.daos.tx().read(c -> sys.daos.incidents().findOverlapping(c, f, to));
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("from", from);
        m.put("to", to);
        m.put("events", events);
        m.put("snapshots", snaps.stream().map(s -> new Object[]{s.at(), s.unitId(), Dtos.round(s.lat()), Dtos.round(s.lon()), s.status()}).toList());
        m.put("incidents", incidents.stream().map(i -> Dtos.incident(i, null)).toList());
        return m;
    }
}
