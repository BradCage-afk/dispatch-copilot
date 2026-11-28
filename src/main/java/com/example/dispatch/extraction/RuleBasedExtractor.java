package com.example.dispatch.extraction;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.LanguageInfo;
import com.example.dispatch.domain.Vulnerable;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Keyword and pattern extractor. Always available, deterministic, and the default in tests. */
public final class RuleBasedExtractor implements Extractor {
    /** Tie-break order when two types score the same. */
    private static final List<IncidentType> ORDER = List.of(IncidentType.FIRE, IncidentType.ACCIDENT,
            IncidentType.CRIME, IncidentType.RESCUE, IncidentType.MEDICAL, IncidentType.OTHER);

    private final LanguageDetector languages = new LanguageDetector();

    @Override public String name() { return "rules"; }

    @Override public boolean available() { return true; }

    @Override
    public Extraction extract(String raw) {
        String text = Text.canonical(raw);
        String norm = Text.lower(text);
        LanguageInfo lang = languages.detect(text);

        Field<IncidentType> type = type(text, norm);
        List<Field<Hazard>> hazards = hazards(text, norm);
        List<Field<Vulnerable>> vulnerable = vulnerable(text, norm);
        Field<Integer> people = people(text, norm);
        Field<Integer> severity = severity(text, norm, type.value(), hazards, vulnerable, people.value());
        Field<String> location = LocationPhrases.extract(text, norm);
        String summary = Summaries.build(type.value(), severity.value(), people.value(),
                hazards.stream().map(Field::value).toList(), vulnerable.stream().map(Field::value).toList(),
                location.value());
        return new Extraction(type, severity, people, hazards, vulnerable, location, summary, lang, name());
    }

    Field<IncidentType> type(String text, String norm) {
        IncidentType best = IncidentType.OTHER, second = null;
        double bestScore = 0, secondScore = 0;
        Text.Hit bestHit = null;
        for (IncidentType t : ORDER) {
            double score = 0;
            Text.Hit firstHit = null;
            for (String k : Lexicon.TYPE.get(t)) {
                for (Text.Hit h : Text.find(norm, k)) {
                    if (Text.negated(norm, h)) continue;
                    score += k.contains(" ") ? 1.5 : 1.0;
                    if (firstHit == null || h.start() < firstHit.start()) firstHit = h;
                }
            }
            if (score > bestScore) {
                secondScore = bestScore; second = best;
                bestScore = score; best = t; bestHit = firstHit;
            } else if (score > secondScore) {
                secondScore = score; second = t;
            }
        }
        if (bestHit == null) return Field.inferred(IncidentType.OTHER, 0.3);
        double margin = (bestScore - secondScore) / bestScore;
        double conf = Math.min(0.95, 0.45 + 0.1 * Math.min(3, bestScore) + 0.2 * margin);
        return Field.of(best, conf, text.substring(bestHit.start(), bestHit.end()), bestHit.start(), bestHit.end());
    }

    List<Field<Hazard>> hazards(String text, String norm) {
        List<Field<Hazard>> out = new ArrayList<>();
        for (Map.Entry<Hazard, List<String>> e : Lexicon.HAZARD.entrySet()) {
            Text.Hit h = firstUnnegated(norm, e.getValue());
            if (h != null) out.add(Field.of(e.getKey(), h.keyword().contains(" ") ? 0.9 : 0.8,
                    text.substring(h.start(), h.end()), h.start(), h.end()));
        }
        return out;
    }

    List<Field<Vulnerable>> vulnerable(String text, String norm) {
        List<Field<Vulnerable>> out = new ArrayList<>();
        for (Map.Entry<Vulnerable, List<String>> e : Lexicon.VULNERABLE.entrySet()) {
            Text.Hit h = firstUnnegated(norm, e.getValue());
            if (h != null) out.add(Field.of(e.getKey(), 0.75, text.substring(h.start(), h.end()), h.start(), h.end()));
        }
        return out;
    }

    private static Text.Hit firstUnnegated(String norm, List<String> keywords) {
        Text.Hit best = null;
        for (String k : keywords) {
            for (Text.Hit h : Text.find(norm, k)) {
                if (Text.negated(norm, h)) continue;
                if (best == null || h.start() < best.start()) best = h;
            }
        }
        return best;
    }

    Field<Integer> people(String text, String norm) {
        List<Text.Token> toks = Text.tokens(norm);
        int best = -1, bs = -1, be = -1;
        for (int i = 0; i < toks.size(); i++) {
            Integer n = number(toks.get(i).text());
            if (n == null) continue;
            // a count followed (within three tokens) by a people noun: "3 people", "teen log", "ಮೂರು ಜನ"
            for (int j = i + 1; j <= Math.min(toks.size() - 1, i + 3); j++) {
                if (isPeopleNoun(toks.get(j).text()) && n > best) {
                    best = n; bs = toks.get(i).start(); be = toks.get(j).end();
                    break;
                }
            }
            // "family of 4", "4 of them"
            if (i >= 2 && toks.get(i - 1).text().equals("of") && isPeopleNoun(toks.get(i - 2).text()) && n > best) {
                best = n; bs = toks.get(i - 2).start(); be = toks.get(i).end();
            }
        }
        if (best > 0) return Field.of(Math.min(best, 500), 0.85, text.substring(bs, be), bs, be);
        Text.Hit many = Text.first(norm, Lexicon.MANY_PEOPLE);
        if (many != null) return Field.of(8, 0.5, text.substring(many.start(), many.end()), many.start(), many.end());
        Text.Hit some = Text.first(norm, Lexicon.SOME_PEOPLE);
        if (some != null) return Field.of(3, 0.4, text.substring(some.start(), some.end()), some.start(), some.end());
        Text.Hit one = Text.first(norm, Lexicon.ONE_PERSON);
        if (one != null) return Field.of(1, 0.6, text.substring(one.start(), one.end()), one.start(), one.end());
        return Field.inferred(1, 0.3);
    }

    private static boolean isPeopleNoun(String tok) {
        for (String n : Lexicon.PEOPLE_NOUNS) if (tok.equals(n) || (Text.hasIndic(n) && tok.startsWith(n))) return true;
        return false;
    }

    static Integer number(String tok) {
        if (tok.matches("\\d{1,3}")) return Integer.parseInt(tok);
        if (tok.matches("[०-९]{1,3}")) return Integer.parseInt(devanagariDigits(tok));
        if (tok.matches("[೦-೯]{1,3}")) return Integer.parseInt(kannadaDigits(tok));
        return Lexicon.NUMBER_WORDS.get(tok);
    }

    private static String devanagariDigits(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) sb.append((char) ('0' + (c - '०')));
        return sb.toString();
    }

    private static String kannadaDigits(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) sb.append((char) ('0' + (c - '೦')));
        return sb.toString();
    }

    Field<Integer> severity(String text, String norm, IncidentType type, List<Field<Hazard>> hazards,
                            List<Field<Vulnerable>> vulnerable, int people) {
        double s = switch (type) {
            case FIRE, ACCIDENT, RESCUE -> 3;
            case MEDICAL -> 3;
            case CRIME -> 2;
            case OTHER -> 1.5;
        };
        for (Field<Hazard> h : hazards) {
            s += switch (h.value()) {
                case TRAPPED, UNCONSCIOUS, WEAPON -> 1.0;
                case BLEEDING, FLOODING -> 0.5;
                case FIRE -> type == IncidentType.FIRE ? 0 : 0.5;
                case SMOKE -> 0.25;
            };
        }
        Text.Hit evidence = null;
        int intens = 0;
        for (String k : Lexicon.INTENSIFIERS) {
            for (Text.Hit h : Text.find(norm, k)) {
                intens++;
                if (evidence == null) evidence = h;
            }
        }
        s += Math.min(2, intens) * 0.6;
        Text.Hit dim = Text.first(norm, Lexicon.DIMINISHERS);
        if (dim != null) { s -= 1.2; evidence = dim; }
        if (people >= 3) s += 0.5;
        if (people >= 8) s += 0.5;
        if (!vulnerable.isEmpty()) s += 0.5;
        int sev = (int) Math.max(1, Math.min(5, Math.round(s)));
        double conf = evidence != null ? 0.7 : hazards.isEmpty() ? 0.45 : 0.6;
        if (evidence == null) return Field.inferred(sev, conf);
        return Field.of(sev, conf, text.substring(evidence.start(), evidence.end()), evidence.start(), evidence.end());
    }
}
