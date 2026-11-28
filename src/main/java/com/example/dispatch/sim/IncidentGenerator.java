package com.example.dispatch.sim;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentStatus;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.Vulnerable;
import com.example.dispatch.geo.TrafficModel;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Random;

/**
 * Seeded generator of structured incidents with realistic time-of-day and spatial patterns:
 * a daily intensity curve with morning and evening peaks, hour-dependent type mix, hotspots that shift from
 * commercial cores (day) to tech corridors (rush hours) to nightlife (late night), plus an optional surge.
 */
public final class IncidentGenerator {
    public record Spec(long at, Incident incident) {}

    /** Relative incident rate by hour of day (IST). */
    static final double[] HOURLY = {0.35, 0.25, 0.2, 0.2, 0.25, 0.4, 0.7, 1.1, 1.6, 1.5, 1.2, 1.1,
            1.1, 1.0, 1.0, 1.1, 1.3, 1.7, 1.9, 1.7, 1.3, 1.0, 0.8, 0.55};

    private static final List<String> TECH = List.of("whitefield", "marathahalli", "bellandur", "electronic_city",
            "manyata", "ecospace", "itpl", "sarjapur_road", "hsr_layout", "kr_puram");
    private static final List<String> CORE = List.of("majestic", "mg_road", "kr_market", "shivajinagar", "chickpet",
            "brigade_road", "commercial_street", "koramangala", "jayanagar", "malleshwaram");
    private static final List<String> NIGHT = List.of("indiranagar", "koramangala", "mg_road", "brigade_road",
            "hebbal_flyover", "silk_board", "hsr_layout");

    private final List<Place> places;
    private final Random rng;

    public IncidentGenerator(List<Place> places, long seed) {
        this.places = places.stream().sorted(Comparator.comparing(Place::id)).toList();
        this.rng = new Random(seed);
    }

    /** {@code n} incidents spread over {@code hours} starting at {@code start}, sorted by time. */
    public List<Spec> generate(int n, long start, double hours) {
        double total = 0;
        int H = (int) Math.ceil(hours);
        double[] w = new double[H];
        for (int h = 0; h < H; h++) { w[h] = HOURLY[hourOf(start + h * 3_600_000L)]; total += w[h]; }
        List<Spec> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            double r = rng.nextDouble() * total;
            int h = 0;
            while (h < H - 1 && r > w[h]) { r -= w[h]; h++; }
            long at = start + h * 3_600_000L + (long) (rng.nextDouble() * 3_600_000L);
            out.add(new Spec(at, make(at, null, null)));
        }
        out.sort(Comparator.comparingLong(Spec::at));
        return out;
    }

    /** A burst of flood reports around one place (the surge period of the benchmark). */
    public List<Spec> surge(String placeId, int n, long start, long durationMs, double radiusM) {
        Place p = places.stream().filter(x -> x.id().equals(placeId)).findFirst().orElseThrow();
        List<Spec> out = new ArrayList<>();
        for (int k = 0; k < n; k++) {
            long at = start + (long) (rng.nextDouble() * durationMs);
            double u = rng.nextDouble();
            IncidentType t = u < 0.6 ? IncidentType.RESCUE : u < 0.85 ? IncidentType.MEDICAL : IncidentType.ACCIDENT;
            GeoPoint pt = p.point().offset(rng.nextGaussian() * radiusM / 2, rng.nextGaussian() * radiusM / 2);
            Incident i = make(at, t, pt);
            if (t == IncidentType.RESCUE) i.hazards.add(Hazard.FLOODING);
            i.locationName = p.name();
            i.placeId = p.id();
            out.add(new Spec(at, i));
        }
        out.sort(Comparator.comparingLong(Spec::at));
        return out;
    }

    private Incident make(long at, IncidentType forced, GeoPoint forcedPoint) {
        int hour = hourOf(at);
        IncidentType t = forced != null ? forced : type(hour);
        Place p = place(hour);
        GeoPoint pt = forcedPoint != null ? forcedPoint : p.point().offset(rng.nextGaussian() * 350, rng.nextGaussian() * 350);
        Incident i = new Incident();
        i.type = t;
        i.severity = severity();
        i.people = rng.nextDouble() < 0.7 ? 1 : 1 + rng.nextInt(rng.nextDouble() < 0.8 ? 4 : 12);
        i.hazards = EnumSet.noneOf(Hazard.class);
        switch (t) {
            case FIRE -> { i.hazards.add(Hazard.FIRE); if (rng.nextDouble() < 0.5) i.hazards.add(Hazard.SMOKE);
                if (rng.nextDouble() < 0.2) i.hazards.add(Hazard.TRAPPED); }
            case ACCIDENT -> { if (rng.nextDouble() < 0.4) i.hazards.add(Hazard.BLEEDING);
                if (rng.nextDouble() < 0.15) i.hazards.add(Hazard.TRAPPED); }
            case MEDICAL -> { if (rng.nextDouble() < 0.3) i.hazards.add(Hazard.UNCONSCIOUS); }
            case CRIME -> { if (rng.nextDouble() < 0.25) i.hazards.add(Hazard.WEAPON);
                if (rng.nextDouble() < 0.15) i.hazards.add(Hazard.BLEEDING); }
            case RESCUE -> { if (rng.nextDouble() < 0.5) i.hazards.add(Hazard.TRAPPED); }
            default -> { }
        }
        i.vulnerable = EnumSet.noneOf(Vulnerable.class);
        double v = rng.nextDouble();
        if (v < 0.12) i.vulnerable.add(Vulnerable.CHILD);
        else if (v < 0.25) i.vulnerable.add(Vulnerable.ELDERLY);
        else if (v < 0.29 && t == IncidentType.MEDICAL) i.vulnerable.add(Vulnerable.PREGNANT);
        if (i.hazards.contains(Hazard.TRAPPED) || i.hazards.contains(Hazard.UNCONSCIOUS)) i.severity = Math.min(5, i.severity + 1);
        if (i.severity == 5) {      // the most severe calls come with their typical life threat and more people
            i.hazards.add(switch (t) {
                case FIRE, RESCUE -> Hazard.TRAPPED;
                case MEDICAL -> Hazard.UNCONSCIOUS;
                case ACCIDENT -> Hazard.BLEEDING;
                case CRIME -> Hazard.WEAPON;
                case OTHER -> Hazard.SMOKE;
            });
            i.people = Math.max(i.people, 2 + rng.nextInt(5));
        }
        i.summary = "Simulated " + t.name().toLowerCase() + " near " + p.name();
        i.locationPhrase = "near " + p.name();
        i.placeId = p.id();
        i.locationName = p.name();
        i.point = pt;
        i.locConfidence = 0.8;
        i.uncertaintyM = 300;
        i.language = "English";
        i.extractor = "sim";
        i.originalText = i.summary;
        i.extractionConfidence = 0.8;
        i.status = IncidentStatus.NEW;
        return i;
    }

    private IncidentType type(int hour) {
        boolean rush = (hour >= 8 && hour < 11) || (hour >= 17 && hour < 21);
        boolean night = hour >= 22 || hour < 5;
        double[] w = {0.12, 0.33, rush ? 0.34 : night ? 0.27 : 0.22, night ? 0.24 : 0.15, 0.04, 0.03};
        double r = rng.nextDouble() * (w[0] + w[1] + w[2] + w[3] + w[4] + w[5]);
        IncidentType[] ts = {IncidentType.FIRE, IncidentType.MEDICAL, IncidentType.ACCIDENT, IncidentType.CRIME,
                IncidentType.RESCUE, IncidentType.OTHER};
        for (int k = 0; k < ts.length; k++) { if (r < w[k]) return ts[k]; r -= w[k]; }
        return IncidentType.OTHER;
    }

    private int severity() {
        double r = rng.nextDouble();
        return r < 0.12 ? 1 : r < 0.40 ? 2 : r < 0.72 ? 3 : r < 0.92 ? 4 : 5;
    }

    private Place place(int hour) {
        boolean rush = (hour >= 8 && hour < 11) || (hour >= 17 && hour < 21);
        boolean night = hour >= 22 || hour < 5;
        double r = rng.nextDouble();
        List<String> hot = rush ? TECH : night ? NIGHT : CORE;
        if (r < 0.45) {
            String id = hot.get(rng.nextInt(hot.size()));
            for (Place p : places) if (p.id().equals(id)) return p;
        }
        List<Place> pool = places.stream().filter(p -> p.kind().equals("neighbourhood") || p.kind().equals("junction")
                || p.kind().equals("landmark")).toList();
        return pool.get(rng.nextInt(pool.size()));
    }

    static int hourOf(long t) { return Instant.ofEpochMilli(t).atZone(TrafficModel.IST).getHour(); }
}
