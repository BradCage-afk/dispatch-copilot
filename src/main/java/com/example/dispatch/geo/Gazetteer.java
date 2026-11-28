package com.example.dispatch.geo;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Place;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Bundled list of Bengaluru landmarks with normalized aliases, plus aliases learned from operator corrections. */
public final class Gazetteer {
    public record Alias(String key, Place place, boolean learned) {}

    private final Map<String, Place> byId = new LinkedHashMap<>();
    private final List<Alias> aliases = new ArrayList<>();
    private final Map<String, List<Alias>> exact = new HashMap<>();
    private final Map<String, Double> learnedBoost = new ConcurrentHashMap<>();

    public Gazetteer(Collection<Place> places) {
        for (Place p : places) {
            byId.put(p.id(), p);
            addAlias(p.name(), p, false);
            for (String a : p.aliases()) addAlias(a, p, false);
        }
    }

    public static List<Place> loadBundled() {
        try (InputStream in = Gazetteer.class.getResourceAsStream("/data/bengaluru_places.json")) {
            JsonNode root = new ObjectMapper().readTree(in);
            List<Place> out = new ArrayList<>();
            for (JsonNode n : root.get("places")) {
                List<String> al = new ArrayList<>();
                n.get("aliases").forEach(a -> al.add(a.asText()));
                out.add(new Place(n.get("id").asText(), n.get("name").asText(), n.get("kind").asText(),
                        new GeoPoint(n.get("lat").asDouble(), n.get("lon").asDouble()), al));
            }
            return out;
        } catch (IOException e) {
            throw new IllegalStateException("cannot read gazetteer", e);
        }
    }

    private synchronized void addAlias(String text, Place p, boolean learned) {
        String key = normalize(text);
        if (key.isBlank()) return;
        Alias a = new Alias(key, p, learned);
        aliases.add(a);
        exact.computeIfAbsent(key, k -> new ArrayList<>()).add(a);
        String compact = key.replace(" ", "");
        if (!compact.equals(key)) exact.computeIfAbsent(compact, k -> new ArrayList<>()).add(a);
    }

    /** Adds a phrase an operator mapped to a place (the correction-aware re-ranker). */
    public void learn(String phrase, String placeId) {
        Place p = byId.get(placeId);
        if (p == null || phrase == null) return;
        String key = normalize(GeocodeRelations.stripRelation(phrase));
        if (key.isBlank()) return;
        if (exact.getOrDefault(key, List.of()).stream().noneMatch(a -> a.place().id().equals(placeId))) {
            addAlias(key, p, true);
        }
        learnedBoost.merge(key + "→" + placeId, 0.05, Double::sum);
    }

    public double boost(String key, String placeId) {
        return Math.min(0.15, learnedBoost.getOrDefault(key + "→" + placeId, 0.0));
    }

    public synchronized List<Alias> aliases() { return List.copyOf(aliases); }

    public List<Alias> exact(String key) { return exact.getOrDefault(key, List.of()); }

    public Place get(String id) { return byId.get(id); }

    public Collection<Place> places() { return byId.values(); }

    /** Lower-case, drop zero-width joiners and punctuation, collapse spaces. */
    public static String normalize(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        boolean space = false;
        for (int i = 0; i < s.length(); i++) {
            char ch = Character.toLowerCase(s.charAt(i));
            if (ch == '‌' || ch == '‍') continue;
            if (Character.isLetterOrDigit(ch) || Character.getType(ch) == Character.NON_SPACING_MARK
                    || Character.getType(ch) == Character.COMBINING_SPACING_MARK) {
                sb.append(ch);
                space = false;
            } else if (!space && sb.length() > 0) {
                sb.append(' ');
                space = true;
            }
        }
        return sb.toString().strip();
    }
}
