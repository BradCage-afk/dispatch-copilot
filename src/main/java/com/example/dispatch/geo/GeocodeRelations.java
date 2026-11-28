package com.example.dispatch.geo;

import com.example.dispatch.domain.Relation;

import java.util.List;
import java.util.Map;

/** Detects and strips "near / opposite / behind / next to" in English, Hindi and Kannada. */
public final class GeocodeRelations {
    private GeocodeRelations() {}

    private static final Map<Relation, List<String>> WORDS = Map.of(
            Relation.OPPOSITE, List.of("opposite to", "opposite", "opp", "in front of", "ke saamne", "ke samne",
                    "के सामने", "edurugade", "eduru", "munde", "ಎದುರು", "ಮುಂದೆ"),
            Relation.BEHIND, List.of("behind", "ke peeche", "ke piche", "के पीछे", "hinde", "ಹಿಂದೆ"),
            Relation.NEXT_TO, List.of("next to", "beside", "adjacent to", "ke bagal", "के बगल", "pakka", "ಪಕ್ಕ"),
            Relation.NEAR, List.of("near", "nr", "close to", "around", "ke paas", "ke pas", "ke nazdeek", "के पास",
                    "के नजदीक", "hattira", "hatra", "bali", "ಹತ್ತಿರ", "ಬಳಿ"));

    private static final List<String> FILLER = List.of("at", "in", "on", "the", "outside", "inside", "mein", "me",
            "par", "pe", "में", "पर", "alli", "nalli", "mein", "area", "side", "ke", "के", "of", "to", "main");

    public static Relation relation(String phrase) {
        String p = " " + phrase.toLowerCase() + " ";
        for (Relation r : List.of(Relation.OPPOSITE, Relation.BEHIND, Relation.NEXT_TO, Relation.NEAR)) {
            for (String w : WORDS.get(r)) {
                if (p.contains(" " + w + " ") || (isIndic(w) && p.contains(w))) return r;
            }
        }
        return Relation.AT;
    }

    /** Removes relation words and fillers, leaving the anchor name. */
    public static String stripRelation(String phrase) {
        String p = " " + Gazetteer.normalize(phrase) + " ";
        for (List<String> ws : WORDS.values()) {
            for (String w : ws) p = p.replace(" " + Gazetteer.normalize(w) + " ", " ");
        }
        for (String f : FILLER) p = p.replace(" " + f + " ", " ");
        for (String f : FILLER) p = p.replace(" " + f + " ", " ");
        return p.strip();
    }

    private static boolean isIndic(String s) {
        for (char c : s.toCharArray()) if (c >= 'ऀ' && c <= '೿') return true;
        return false;
    }
}
