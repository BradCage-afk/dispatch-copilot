package com.example.dispatch.geo;

import com.example.dispatch.domain.Place;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Offline evaluation of the correction-aware re-ranker. Callers describe places in their own spellings (vowel and
 * consonant transliteration shifts, extra words like "signal" or "cross", dropped tokens, typos). Operators correct
 * the pins the base geocoder gets wrong; those corrections become learned aliases with a small boost. We then measure
 * top-1 location accuracy on later calls: repeated phrasings (seen in the correction log) and new phrasings.
 * Synthetic by construction; the split is fixed by seed. Run: ./correction-eval.sh
 */
public final class CorrectionRerankEval {
    public record Result(int logged, int repeatN, double repeatBefore, double repeatAfter, int newN, double newBefore,
                         double newAfter) {}

    record Call(String phrase, String placeId, int variant) {}

    public static Result run(long seed) {
        List<Place> places = Gazetteer.loadBundled().stream().filter(p -> p.name().matches("[A-Za-z .()'-]+")).toList();
        Random r = new Random(seed);
        List<Call> log = new ArrayList<>(), repeat = new ArrayList<>(), fresh = new ArrayList<>();
        for (Place p : places) {
            String base = p.name().replaceAll("\\(.*?\\)", "").trim().toLowerCase(Locale.ROOT);
            for (int v = 0; v < 4; v++) {
                String phrase = variant(base, r);
                for (int occ = 0; occ < 3; occ++) {
                    Call c = new Call("near " + phrase, p.id(), v);
                    if (v == 3) fresh.add(c);              // never seen by operators
                    else if (occ == 0) log.add(c);         // first caller: operator corrects if wrong
                    else repeat.add(c);                    // later callers reuse the phrasing
                }
            }
        }
        Gazetteer before = new Gazetteer(Gazetteer.loadBundled());
        Geocoder g0 = new Geocoder(before);
        Gazetteer learned = new Gazetteer(Gazetteer.loadBundled());
        Geocoder g1 = new Geocoder(learned);
        int logged = 0;
        for (Call c : log) {
            if (!c.placeId().equals(g0.resolve(c.phrase(), c.phrase()).placeId())) {
                learned.learn(c.phrase(), c.placeId());
                logged++;
            }
        }
        return new Result(logged, repeat.size(), acc(g0, repeat), acc(g1, repeat), fresh.size(), acc(g0, fresh), acc(g1, fresh));
    }

    static double acc(Geocoder g, List<Call> calls) {
        int ok = 0;
        for (Call c : calls) if (c.placeId().equals(g.resolve(c.phrase(), c.phrase()).placeId())) ok++;
        return Math.round(1000.0 * ok / calls.size()) / 10.0;
    }

    /** Two to three caller-style distortions of a place name. */
    static String variant(String s, Random r) {
        String[][] subs = {{"aa", "a"}, {"ee", "i"}, {"oo", "u"}, {"th", "t"}, {"v", "w"}, {"sh", "s"}, {"ll", "l"},
                {"a", "aa"}, {"u", "oo"}, {"halli", "hali"}, {"nagar", "nagara"}, {"pura", "puram"}, {"road", "rd"},
                {"junction", "jn"}, {"station", "stn"}, {"hospital", "hospitl"}};
        String out = s;
        int edits = 2 + r.nextInt(2);
        for (int k = 0; k < edits; k++) {
            int op = r.nextInt(5);
            if (op <= 1) {
                String[] sub = subs[r.nextInt(subs.length)];
                if (out.contains(sub[0])) out = out.replaceFirst(sub[0], sub[1]);
            } else if (op == 2) {
                out = out + " " + new String[]{"signal", "cross", "stop", "side", "circle", "main road"}[r.nextInt(6)];
            } else if (op == 3 && out.length() > 6) {
                int i = 1 + r.nextInt(out.length() - 3);
                out = out.substring(0, i) + out.substring(i + 1);
            } else {
                String[] t = out.split(" ");
                if (t.length > 2) out = String.join(" ", java.util.Arrays.copyOf(t, t.length - 1));
            }
        }
        return out;
    }

    public static void main(String[] args) {
        System.out.println("Correction-aware re-ranker, offline evaluation (synthetic caller spellings, 5 seeds)");
        System.out.printf("%-6s %8s %10s %10s %10s %10s %10s%n", "seed", "logged", "repeat-before", "repeat-after", "new-before", "new-after", "n(rep/new)");
        double[] sum = new double[4];
        for (long seed = 1; seed <= 5; seed++) {
            Result x = run(seed);
            System.out.printf("%-6d %8d %12.1f%% %11.1f%% %9.1f%% %9.1f%% %6d/%d%n", seed, x.logged(), x.repeatBefore(),
                    x.repeatAfter(), x.newBefore(), x.newAfter(), x.repeatN(), x.newN());
            sum[0] += x.repeatBefore(); sum[1] += x.repeatAfter(); sum[2] += x.newBefore(); sum[3] += x.newAfter();
        }
        System.out.printf("mean   repeated phrasings %.1f%% -> %.1f%%   new phrasings %.1f%% -> %.1f%%%n",
                sum[0] / 5, sum[1] / 5, sum[2] / 5, sum[3] / 5);
    }
}
