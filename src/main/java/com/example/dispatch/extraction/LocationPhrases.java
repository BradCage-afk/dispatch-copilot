package com.example.dispatch.extraction;

import com.example.dispatch.domain.Field;

import java.util.List;

/**
 * Finds the location phrase in a message. English markers precede the place ("near Silk Board"),
 * Hindi and Kannada postpositions follow it ("Silk Board ke paas", "ಸಿಲ್ಕ್ ಬೋರ್ಡ್ ಹತ್ತಿರ"), and Kannada
 * locative suffixes attach to it ("ಕೋರಮಂಗಲದಲ್ಲಿ", "koramangaladalli"). The phrase keeps its relation word
 * so the geocoder can turn "opposite X" into an anchor plus an offset.
 */
public final class LocationPhrases {
    private LocationPhrases() {}

    private static final List<String> STRONG = List.of("in front of", "next to", "opposite to", "opposite", "opp",
            "behind", "beside", "near", "nr", "close to");
    private static final List<String> KN_SUFFIX = List.of("ದಲ್ಲಿ", "ನಲ್ಲಿ", "ಯಲ್ಲಿ", "ಲ್ಲಿ", "dalli", "nalli", "yalli");

    record Candidate(int start, int end, int strength) {}

    public static Field<String> extract(String text, String norm) {
        List<Text.Token> toks = Text.tokens(norm);
        Candidate best = null;
        for (int i = 0; i < toks.size(); i++) {
            Candidate c = prefixCandidate(toks, i);
            if (c == null) c = suffixCandidate(toks, i);
            if (c == null) c = attachedSuffix(toks, i);
            if (c != null && (best == null || c.strength > best.strength)) best = c;
        }
        if (best == null) return Field.inferred(null, 0.0);
        String phrase = text.substring(best.start, best.end);
        double conf = best.strength >= 3 ? 0.8 : best.strength == 2 ? 0.65 : 0.5;
        return Field.of(phrase, conf, phrase, best.start, best.end);
    }

    /** "near the Silk Board junction" -> marker plus up to five content tokens. */
    private static Candidate prefixCandidate(List<Text.Token> toks, int i) {
        for (String m : Lexicon.PREFIX_MARKERS) {
            int len = matchSeq(toks, i, m);
            if (len == 0) continue;
            int j = i + len;
            while (j < toks.size() && toks.get(j).text().equals("the") && !toks.get(j).breakBefore()) j++;
            int k = j;
            while (k < toks.size() && k - j < 5 && !toks.get(k).breakBefore() && !isStop(toks.get(k).text())) k++;
            if (k == j) return null;
            int strength = STRONG.contains(m) ? 3 : 1;
            if (k - j >= 2) strength++;
            return new Candidate(toks.get(i).start(), toks.get(k - 1).end(), strength);
        }
        return null;
    }

    /** "Silk Board ke paas" -> up to four tokens before a postposition, plus the postposition. */
    private static Candidate suffixCandidate(List<Text.Token> toks, int i) {
        for (String m : Lexicon.SUFFIX_MARKERS) {
            int len = matchSeq(toks, i, m);
            if (len == 0) continue;
            int k = i;
            while (k > 0 && i - k < 4 && !toks.get(k).breakBefore() && !isStop(toks.get(k - 1).text())
                    && !isMarker(toks.get(k - 1).text())) k--;
            if (k == i) return null;
            boolean weak = m.equals("me") || m.equals("mein") || m.equals("par") || m.equals("pe") || m.equals("में")
                    || m.equals("पर") || m.equals("alli") || m.equals("nalli");
            int strength = weak ? 1 : 3;
            if (i - k >= 2) strength++;
            return new Candidate(toks.get(k).start(), toks.get(i + len - 1).end(), strength);
        }
        return null;
    }

    /** "ಕೋರಮಂಗಲದಲ್ಲಿ" or "silk board bali" style attached locatives. */
    private static Candidate attachedSuffix(List<Text.Token> toks, int i) {
        String t = toks.get(i).text();
        for (String suf : KN_SUFFIX) {
            if (t.length() > suf.length() + 2 && t.endsWith(suf)) {
                int k = i;
                while (k > 0 && i - k < 2 && !toks.get(k).breakBefore() && !isStop(toks.get(k - 1).text())) k--;
                return new Candidate(toks.get(k).start(), toks.get(i).end(), 2);
            }
        }
        return null;
    }

    private static int matchSeq(List<Text.Token> toks, int i, String marker) {
        String[] parts = marker.split(" ");
        if (i + parts.length > toks.size()) return 0;
        for (int p = 0; p < parts.length; p++) {
            if (!toks.get(i + p).text().equals(parts[p])) return 0;
            if (p > 0 && toks.get(i + p).breakBefore()) return 0;
        }
        return parts.length;
    }

    private static boolean isStop(String tok) {
        return Lexicon.STOP.contains(tok) || tok.matches("\\d+");
    }

    private static boolean isMarker(String tok) {
        return Lexicon.PREFIX_MARKERS.contains(tok);
    }
}
