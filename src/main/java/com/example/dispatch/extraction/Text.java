package com.example.dispatch.extraction;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;

/** Text helpers. Every transformation here keeps string length so evidence offsets stay valid. */
public final class Text {
    private Text() {}

    public record Token(String text, int start, int end, boolean breakBefore) {}

    public record Hit(String keyword, int start, int end) {}

    /** Canonical form stored and shown: Unicode NFC, trimmed, control characters removed. */
    public static String canonical(String raw) {
        String s = Normalizer.normalize(raw, Normalizer.Form.NFC);
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '\n' || ch == '\t' || ch == '\r') sb.append(' ');
            else if (!Character.isISOControl(ch)) sb.append(ch);
        }
        return sb.toString().strip();
    }

    /** Lower-cases character by character, so the result has exactly the same length. */
    public static String lower(String s) {
        char[] out = new char[s.length()];
        for (int i = 0; i < s.length(); i++) out[i] = Character.toLowerCase(s.charAt(i));
        return new String(out);
    }

    public static boolean isWordChar(char ch) {
        return Character.isLetterOrDigit(ch) || Character.getType(ch) == Character.NON_SPACING_MARK
                || Character.getType(ch) == Character.COMBINING_SPACING_MARK || ch == '‌' || ch == '‍'
                || ch == '\'' || ch == '-';
    }

    public static boolean isLatin(char ch) {
        return (ch >= 'a' && ch <= 'z') || (ch >= 'A' && ch <= 'Z');
    }

    public static boolean hasIndic(String s) {
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if ((ch >= 'ऀ' && ch <= 'ॿ') || (ch >= 'ಀ' && ch <= '೿')) return true;
        }
        return false;
    }

    /** Splits into word tokens; breakBefore marks a punctuation boundary between this token and the previous one. */
    public static List<Token> tokens(String s) {
        List<Token> out = new ArrayList<>();
        int i = 0;
        boolean brk = true;
        while (i < s.length()) {
            char ch = s.charAt(i);
            if (isWordChar(ch) && ch != '\'' && ch != '-') {
                int j = i;
                while (j < s.length() && isWordChar(s.charAt(j))) j++;
                out.add(new Token(s.substring(i, j), i, j, brk));
                brk = false;
                i = j;
            } else {
                if (".,!?;:|()[]\"".indexOf(ch) >= 0 || ch == '।') brk = true;
                i++;
            }
        }
        return out;
    }

    /**
     * Finds every occurrence of a keyword in lower-cased text. Latin keywords need word boundaries
     * (a trailing '*' allows a suffix); Indic keywords match as substrings.
     */
    public static List<Hit> find(String norm, String keyword) {
        boolean prefix = keyword.endsWith("*");
        String k = prefix ? keyword.substring(0, keyword.length() - 1) : keyword;
        boolean indic = hasIndic(k);
        List<Hit> hits = new ArrayList<>();
        int from = 0;
        while (true) {
            int at = norm.indexOf(k, from);
            if (at < 0) break;
            int end = at + k.length();
            boolean ok = true;
            if (!indic) {
                if (at > 0 && isLatinOrDigit(norm.charAt(at - 1))) ok = false;
                if (!prefix && end < norm.length() && isLatinOrDigit(norm.charAt(end))) ok = false;
            }
            if (ok) {
                int e = end;
                if (prefix || indic) while (e < norm.length() && isWordChar(norm.charAt(e)) && norm.charAt(e) != '-') e++;
                hits.add(new Hit(keyword, at, e));
            }
            from = at + 1;
        }
        return hits;
    }

    private static boolean isLatinOrDigit(char ch) {
        return isLatin(ch) || Character.isDigit(ch);
    }

    /** First hit of any keyword (earliest position, longest keyword on ties). */
    public static Hit first(String norm, List<String> keywords) {
        Hit best = null;
        for (String k : keywords) {
            for (Hit h : find(norm, k)) {
                if (best == null || h.start() < best.start()
                        || (h.start() == best.start() && h.end() - h.start() > best.end() - best.start())) best = h;
            }
        }
        return best;
    }

    /** True when a negation word sits just before the hit ("no fire", "not bleeding", "koi ... nahi"). */
    public static boolean negated(String norm, Hit h) {
        int from = Math.max(0, h.start() - 12);
        String before = norm.substring(from, h.start());
        String after = norm.substring(h.end(), Math.min(norm.length(), h.end() + 10));
        return before.matches(".*\\b(no|not|without|never)\\s+(one\\s+)?$")
                || after.matches("^\\s*(nahi|nahin|illa|नहीं|ಇಲ್ಲ)\\b.*") || after.startsWith(" नहीं") || after.startsWith(" ಇಲ್ಲ");
    }
}
