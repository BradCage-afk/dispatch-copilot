package com.example.dispatch.ml;

import java.util.HashMap;
import java.util.Map;

/**
 * Exact re-implementation of scikit-learn's TfidfVectorizer(analyzer="char_wb", lowercase=True,
 * sublinear_tf=True, norm="l2") so Java features match the Python training features bit for bit
 * (verified by MlParityTest against vectors exported at training time).
 */
public final class TfidfFeaturizer {
    private final Map<String, Integer> vocab;
    private final float[] idf;
    private final int minN, maxN;

    public TfidfFeaturizer(Map<String, Integer> vocab, float[] idf, int minN, int maxN) {
        this.vocab = vocab;
        this.idf = idf;
        this.minN = minN;
        this.maxN = maxN;
    }

    public int dimension() { return idf.length; }

    /** Sparse TF-IDF vector as index -> value. */
    public Map<Integer, Float> transform(String text) {
        Map<Integer, Integer> counts = new HashMap<>();
        for (String g : ngrams(text)) {
            Integer idx = vocab.get(g);
            if (idx != null) counts.merge(idx, 1, Integer::sum);
        }
        Map<Integer, Float> v = new HashMap<>();
        double norm = 0;
        for (Map.Entry<Integer, Integer> e : counts.entrySet()) {
            double tf = 1 + Math.log(e.getValue());
            double x = tf * idf[e.getKey()];
            v.put(e.getKey(), (float) x);
            norm += x * x;
        }
        if (norm > 0) {
            double n = Math.sqrt(norm);
            v.replaceAll((k, x) -> (float) (x / n));
        }
        return v;
    }

    public float[] dense(String text) {
        float[] d = new float[idf.length];
        transform(text).forEach((k, x) -> d[k] = x);
        return d;
    }

    /** char_wb n-grams: each whitespace-separated word padded with one space on both sides. */
    public java.util.List<String> ngrams(String text) {
        String lower = pyLower(text);
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String w : lower.split("\\s+")) {
            if (w.isEmpty()) continue;
            int[] cps = (" " + w + " ").codePoints().toArray();
            int len = cps.length;
            for (int n = minN; n <= maxN; n++) {
                int offset = 0;
                out.add(new String(cps, offset, Math.min(n, len - offset)));
                while (offset + n < len) {
                    offset++;
                    out.add(new String(cps, offset, n));
                }
                if (offset == 0) break;
            }
        }
        return out;
    }

    private static String pyLower(String s) {
        StringBuilder sb = new StringBuilder(s.length());
        s.codePoints().forEach(cp -> sb.appendCodePoint(Character.toLowerCase(cp)));
        return sb.toString();
    }

    public Map<String, Integer> vocab() { return vocab; }
}
