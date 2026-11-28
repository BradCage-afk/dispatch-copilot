package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.LocationResolution;
import com.example.dispatch.domain.Place;
import com.example.dispatch.domain.Relation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves a location phrase to a point with a confidence and an uncertainty radius.
 * Matching: exact alias lookup, then Jaro-Winkler over aliases that share the first letter and a similar
 * length. Longer matches win ties. Operator corrections add learned aliases and a small boost.
 */
public final class Geocoder {
    public static final GeoPoint CITY_CENTRE = new GeoPoint(12.9716, 77.5946);
    private static final double FUZZY_MIN = 0.88;
    private static final Pattern COORDS = Pattern.compile("(1[23]\\.\\d{3,})\\s*[, ]\\s*(77\\.\\d{3,})");
    private static final List<String> KN_SUFFIXES = List.of("ದಲ್ಲಿ", "ನಲ್ಲಿ", "ಯಲ್ಲಿ", "ಲ್ಲಿ", "ದ", "ನ", "dalli",
            "nalli", "yalli", "dha", "da");
    private static final Map<String, String> KIND_WORDS = Map.of("metro", "metro", "hospital", "hospital",
            "police", "police_station", "fire station", "fire_station", "junction", "junction", "flyover", "flyover",
            "lake", "landmark", "circle", "junction", "signal", "junction");

    private final Gazetteer gazetteer;
    private final Map<Character, List<Gazetteer.Alias>> byFirst = new HashMap<>();
    private int indexedSize = -1;

    public Geocoder(Gazetteer gazetteer) { this.gazetteer = gazetteer; }

    public Gazetteer gazetteer() { return gazetteer; }

    /** score ranks candidates (with tie-break bonuses); sim is the raw similarity used for confidence. */
    private record Match(Place place, double score, double sim, String matched, boolean exact) {}

    public LocationResolution resolve(String phrase, String fullText) {
        if (fullText != null) {
            Matcher m = COORDS.matcher(fullText);
            if (m.find()) {
                GeoPoint p = new GeoPoint(Double.parseDouble(m.group(1)), Double.parseDouble(m.group(2)));
                return new LocationResolution(null, String.format("%.5f, %.5f", p.lat(), p.lon()), p, 0.99, 30,
                        Relation.AT, m.group());
            }
        }
        LocationResolution fromPhrase = phrase == null || phrase.isBlank() ? null : resolvePhrase(phrase, 1.0);
        if (fromPhrase != null && fromPhrase.confidence() >= 0.6) return fromPhrase;
        LocationResolution fromText = fullText == null ? null : resolvePhrase(fullText, 0.9);
        LocationResolution best = better(fromPhrase, fromText);
        return best != null ? best : unresolved(phrase);
    }

    private static LocationResolution better(LocationResolution a, LocationResolution b) {
        if (a == null) return b;
        if (b == null) return a;
        return b.confidence() > a.confidence() ? b : a;
    }

    public static LocationResolution unresolved(String phrase) {
        return new LocationResolution(null, "Unresolved location (needs operator)", CITY_CENTRE, 0.05, 8000,
                Relation.AT, phrase);
    }

    /** Resolves one phrase; {@code penalty} scales confidence when scanning the whole message instead. */
    LocationResolution resolvePhrase(String phrase, double penalty) {
        Relation rel = GeocodeRelations.relation(phrase);
        String anchor = GeocodeRelations.stripRelation(phrase);
        Match m = bestMatch(anchor, Gazetteer.normalize(phrase));
        if (m == null) return null;
        double conf = m.exact ? 0.92 : 0.5 + (Math.min(1, m.sim) - FUZZY_MIN) / (1 - FUZZY_MIN) * 0.35;
        conf = Math.min(0.97, conf + gazetteer.boost(m.matched, m.place.id()));
        if (rel != Relation.AT) conf -= 0.05;
        conf *= penalty;
        int radius = (int) Math.round(baseRadius(m.place.kind()) + rel.offsetM + (1 - conf) * 800);
        String name = rel == Relation.AT ? m.place.name() : relationLabel(rel) + " " + m.place.name();
        return new LocationResolution(m.place.id(), name, m.place.point(), round(conf), radius, rel, m.matched);
    }

    private static String relationLabel(Relation r) {
        return switch (r) {
            case NEAR -> "Near";
            case OPPOSITE -> "Opposite";
            case BEHIND -> "Behind";
            case NEXT_TO -> "Next to";
            case AT -> "At";
        };
    }

    private static double round(double v) { return Math.round(v * 1000) / 1000.0; }

    static int baseRadius(String kind) {
        return switch (kind) {
            case "neighbourhood" -> 1200;
            case "landmark", "flyover" -> 250;
            case "junction" -> 150;
            default -> 150;
        };
    }

    private Match bestMatch(String anchor, String wholeNorm) {
        indexIfNeeded();
        List<String> toks = new ArrayList<>();
        for (String t : anchor.split(" ")) if (!t.isBlank()) toks.add(stripSuffix(t));
        Match best = null;
        for (int n = Math.min(5, toks.size()); n >= 1; n--) {
            for (int i = 0; i + n <= toks.size(); i++) {
                String gram = String.join(" ", toks.subList(i, i + n));
                String compact = gram.replace(" ", "");
                if (compact.length() < 3) continue;
                Match m = matchGram(gram, compact, n, wholeNorm);
                if (m != null && (best == null || m.score > best.score)) best = m;
            }
        }
        return best;
    }

    private Match matchGram(String gram, String compact, int n, String wholeNorm) {
        Match best = null;
        for (String key : List.of(gram, compact)) {
            for (Gazetteer.Alias a : gazetteer.exact(key)) {
                double s = 1.0 + 0.02 * n + kindBonus(wholeNorm, a.place()) + gazetteer.boost(a.key(), a.place().id());
                if (best == null || s > best.score) best = new Match(a.place(), s, 1.0, a.key(), true);
            }
        }
        if (best != null) return best;
        List<Gazetteer.Alias> pool = byFirst.getOrDefault(compact.charAt(0), List.of());
        for (Gazetteer.Alias a : pool) {
            String ac = a.key().replace(" ", "");
            int diff = Math.abs(ac.length() - compact.length());
            if (diff > 0.35 * Math.max(ac.length(), compact.length())) continue;
            double sim = JaroWinkler.similarity(compact, ac);
            if (ac.length() < 5) sim -= 0.05;   // short aliases are risky
            if (sim < FUZZY_MIN) continue;
            double s = sim + 0.02 * n + kindBonus(wholeNorm, a.place()) + gazetteer.boost(a.key(), a.place().id());
            if (best == null || s > best.score) best = new Match(a.place(), s, sim, a.key(), false);
        }
        return best;
    }

    private static double kindBonus(String wholeNorm, Place p) {
        for (Map.Entry<String, String> e : KIND_WORDS.entrySet()) {
            if (wholeNorm.contains(e.getKey()) && p.kind().equals(e.getValue())) return 0.03;
        }
        return 0;
    }

    private static String stripSuffix(String tok) {
        for (String s : KN_SUFFIXES) {
            if (tok.length() >= s.length() + 3 && tok.endsWith(s)) return tok.substring(0, tok.length() - s.length());
        }
        return tok;
    }

    private synchronized void indexIfNeeded() {
        List<Gazetteer.Alias> all = gazetteer.aliases();
        if (all.size() == indexedSize) return;
        byFirst.clear();
        for (Gazetteer.Alias a : all) {
            String ac = a.key().replace(" ", "");
            if (!ac.isEmpty()) byFirst.computeIfAbsent(ac.charAt(0), k -> new ArrayList<>()).add(a);
        }
        indexedSize = all.size();
    }
}
