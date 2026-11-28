package com.example.dispatch.extraction;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.LocationResolution;
import com.example.dispatch.geo.Gazetteer;
import com.example.dispatch.geo.Geocoder;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** Evaluates the rule-based extractor + geocoder on 48 labeled messages across languages. */
class ExtractionCasesTest {
    record Case(String text, String type, String place, Set<Hazard> hazards, int sevMin, int sevMax, Integer people,
                String lang) {}

    static List<Case> cases = new ArrayList<>();
    static Geocoder geocoder;

    @BeforeAll
    static void load() throws IOException {
        geocoder = new Geocoder(new Gazetteer(Gazetteer.loadBundled()));
        try (InputStream in = ExtractionCasesTest.class.getResourceAsStream("/extraction_cases.tsv")) {
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank() || line.startsWith("#")) continue;
                String[] f = line.split("\t");
                Set<Hazard> hz = EnumSet.noneOf(Hazard.class);
                if (!f[3].equals("-")) for (String h : f[3].split(",")) hz.add(Hazard.valueOf(h));
                String[] sev = f[4].split("-");
                cases.add(new Case(f[0], f[1], f[2], hz, Integer.parseInt(sev[0]), Integer.parseInt(sev[1]),
                        f[5].equals("-") ? null : Integer.parseInt(f[5]), f[6]));
            }
        }
    }

    @Test
    void trainedHybridAlsoHandlesTheHandWrittenCases() {
        var ex = new com.example.dispatch.ml.MlExtractor(com.example.dispatch.ml.MlModel.loadBundled(false));
        int type = 0, sev = 0;
        StringBuilder misses = new StringBuilder();
        for (Case c : cases) {
            Extraction e = ex.extract(c.text);
            if (e.type().value().name().equals(c.type)) type++;
            else misses.append("  ").append(c.lang).append(": ").append(c.text).append(" -> ").append(e.type().value()).append('\n');
            if (Math.abs(e.severity().value() - (c.sevMin + c.sevMax) / 2.0) <= 1.5) sev++;
        }
        System.out.printf("%nTrained hybrid on the %d hand-written cases: type %.1f%%, severity near range %.1f%%%n%s",
                cases.size(), 100.0 * type / cases.size(), 100.0 * sev / cases.size(), misses);
        assertTrue(type >= 0.85 * cases.size());
    }

    @Test
    void ruleBasedExtractorMeetsAccuracyTargets() {
        RuleBasedExtractor ex = new RuleBasedExtractor();
        int type = 0, place = 0, sev = 0, people = 0, peopleN = 0, hzTp = 0, hzFn = 0, hzFp = 0;
        StringBuilder misses = new StringBuilder();
        for (Case c : cases) {
            Extraction e = ex.extract(c.text);
            LocationResolution loc = geocoder.resolve(e.location().value(), c.text);
            boolean okType = e.type().value().name().equals(c.type);
            boolean okPlace = c.place.equals(loc.placeId());
            boolean okSev = e.severity().value() >= c.sevMin && e.severity().value() <= c.sevMax;
            Set<Hazard> got = e.hazardValues().isEmpty() ? EnumSet.noneOf(Hazard.class) : EnumSet.copyOf(e.hazardValues());
            for (Hazard h : c.hazards) if (got.contains(h)) hzTp++; else hzFn++;
            for (Hazard h : got) if (!c.hazards.contains(h)) hzFp++;
            if (okType) type++;
            if (okPlace) place++;
            if (okSev) sev++;
            if (c.people != null) { peopleN++; if (e.people().value().equals(c.people)) people++; }
            if (!okType || !okPlace || !okSev || !got.containsAll(c.hazards)) {
                misses.append(String.format("  [%s] %s%n     type=%s%s place=%s%s(%s) sev=%d%s hz=%s phrase=%s%n", c.lang,
                        c.text, e.type().value(), okType ? "" : "(want " + c.type + ")", loc.placeId(),
                        okPlace ? "" : "(want " + c.place + ")", loc.matched(), e.severity().value(),
                        okSev ? "" : "(want " + c.sevMin + "-" + c.sevMax + ")", got, e.location().value()));
            }
        }
        int n = cases.size();
        double hzP = hzTp / (double) Math.max(1, hzTp + hzFp), hzR = hzTp / (double) Math.max(1, hzTp + hzFn);
        System.out.printf("%nRule-based extractor evaluation (%d labeled messages)%n", n);
        System.out.printf("  type accuracy      %5.1f%%%n", 100.0 * type / n);
        System.out.printf("  location top-1     %5.1f%%%n", 100.0 * place / n);
        System.out.printf("  severity in range  %5.1f%%%n", 100.0 * sev / n);
        System.out.printf("  people exact       %5.1f%% (%d labeled)%n", 100.0 * people / peopleN, peopleN);
        System.out.printf("  hazards P/R        %.2f / %.2f%n", hzP, hzR);
        System.out.print(misses);
        assertTrue(n >= 40, "need at least 40 labeled messages");
        assertTrue(type >= 0.9 * n, "type accuracy below 90%");
        assertTrue(place >= 0.85 * n, "location accuracy below 85%");
        assertTrue(sev >= 0.8 * n, "severity accuracy below 80%");
        assertTrue(hzR >= 0.8 && hzP >= 0.8, "hazard precision/recall below 0.8");
    }
}
