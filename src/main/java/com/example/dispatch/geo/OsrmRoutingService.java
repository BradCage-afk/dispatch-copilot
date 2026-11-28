package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * OSRM HTTP routing (public demo server by default). On failure it backs off for a minute so a dead network
 * never slows the pipeline; the fallback chain then uses the bundled graph.
 */
public final class OsrmRoutingService implements RoutingService {
    private final String baseUrl;
    private final TrafficModel traffic;
    private final HttpClient http;
    private final Duration timeout;
    private final ObjectMapper json = new ObjectMapper();
    private volatile long disabledUntil;

    public OsrmRoutingService(String baseUrl, TrafficModel traffic, Duration timeout) {
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.traffic = traffic;
        this.timeout = timeout;
        this.http = HttpClient.newBuilder().connectTimeout(timeout).build();
    }

    @Override public String name() { return "osrm"; }

    public boolean healthy() { return System.currentTimeMillis() >= disabledUntil; }

    @Override
    public Route route(GeoPoint from, GeoPoint to, long simTimeMs) {
        if (!healthy()) throw new IllegalStateException("osrm backing off");
        String url = String.format(Locale.ROOT, "%s/route/v1/driving/%.6f,%.6f;%.6f,%.6f?overview=simplified&geometries=geojson",
                baseUrl, from.lon(), from.lat(), to.lon(), to.lat());
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url)).timeout(timeout)
                    .header("User-Agent", "dispatch-copilot-prototype").GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() != 200) throw new IllegalStateException("osrm status " + res.statusCode());
            JsonNode r = json.readTree(res.body()).path("routes").path(0);
            if (r.isMissingNode()) throw new IllegalStateException("osrm: no route");
            List<GeoPoint> pts = new ArrayList<>();
            for (JsonNode c : r.path("geometry").path("coordinates")) pts.add(new GeoPoint(c.get(1).asDouble(), c.get(0).asDouble()));
            if (pts.isEmpty()) pts = List.of(from, to);
            return new Route(pts, r.path("distance").asDouble(), r.path("duration").asDouble() * traffic.multiplier(simTimeMs), name());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        } catch (Exception e) {
            disabledUntil = System.currentTimeMillis() + 60_000;
            throw new IllegalStateException("osrm failed: " + e.getMessage(), e);
        }
    }
}
