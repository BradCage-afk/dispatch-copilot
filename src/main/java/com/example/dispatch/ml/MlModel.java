package com.example.dispatch.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;

/**
 * The trained incident-type and severity classifiers. Inference uses ONNX Runtime when the .onnx files and the
 * native runtime are present, and otherwise the pure-Java logistic regression with the same exported weights.
 */
public final class MlModel {
    public record Prediction(String label, double confidence, double[] probabilities, String[] classes) {}

    private final TfidfFeaturizer featurizer;
    private final LogisticModel type, severity;
    private final OnnxClassifier typeOnnx, severityOnnx;
    private final String version;

    MlModel(TfidfFeaturizer f, LogisticModel type, LogisticModel severity, OnnxClassifier typeOnnx,
            OnnxClassifier severityOnnx, String version) {
        this.featurizer = f;
        this.type = type;
        this.severity = severity;
        this.typeOnnx = typeOnnx;
        this.severityOnnx = severityOnnx;
        this.version = version;
    }

    /** Loads /models/tfidf_lr.json (+ optional .onnx files). Returns null when no model is bundled. */
    public static MlModel loadBundled(boolean useOnnx) {
        try (InputStream in = MlModel.class.getResourceAsStream("/models/tfidf_lr.json")) {
            if (in == null) return null;
            JsonNode root = new ObjectMapper().readTree(in);
            Map<String, Integer> vocab = new HashMap<>();
            Iterator<Map.Entry<String, JsonNode>> it = root.get("vocab").fields();
            while (it.hasNext()) { var e = it.next(); vocab.put(e.getKey(), e.getValue().asInt()); }
            float[] idf = floats(root.get("idf"));
            TfidfFeaturizer f = new TfidfFeaturizer(vocab, idf, root.get("ngram_min").asInt(), root.get("ngram_max").asInt());
            OnnxClassifier to = useOnnx ? OnnxClassifier.load("/models/type.onnx") : null;
            OnnxClassifier so = useOnnx ? OnnxClassifier.load("/models/severity.onnx") : null;
            return new MlModel(f, head(root.get("type"), idf.length), head(root.get("severity"), idf.length), to, so,
                    root.path("version").asText("unknown"));
        } catch (Exception e) {
            throw new IllegalStateException("cannot load ML model", e);
        }
    }

    /** Weights are stored sparsely as {class: {feature: weight}} to keep the file small. */
    private static LogisticModel head(JsonNode h, int dim) {
        JsonNode cls = h.get("classes");
        String[] classes = new String[cls.size()];
        for (int i = 0; i < classes.length; i++) classes[i] = cls.get(i).asText();
        float[][] coef = new float[classes.length][dim];
        for (int c = 0; c < classes.length; c++) {
            JsonNode row = h.get("coef").get(c);
            JsonNode idx = row.get("i"), val = row.get("v");
            for (int k = 0; k < idx.size(); k++) coef[c][idx.get(k).asInt()] = (float) val.get(k).asDouble();
        }
        return new LogisticModel(classes, coef, floats(h.get("intercept")));
    }

    private static float[] floats(JsonNode a) {
        float[] f = new float[a.size()];
        for (int i = 0; i < f.length; i++) f[i] = (float) a.get(i).asDouble();
        return f;
    }

    public Prediction predictType(String text) { return predict(text, type, typeOnnx); }

    public Prediction predictSeverity(String text) { return predict(text, severity, severityOnnx); }

    private Prediction predict(String text, LogisticModel lr, OnnxClassifier onnx) {
        double[] p = null;
        if (onnx != null) {
            try { p = onnx.probabilities(featurizer.dense(text)); } catch (Exception ignored) { p = null; }
        }
        if (p == null) p = lr.probabilities(featurizer.transform(text));
        int best = 0;
        for (int i = 1; i < p.length; i++) if (p[i] > p[best]) best = i;
        return new Prediction(lr.classes[best], p[best], p, lr.classes);
    }

    /** The word whose n-grams pushed hardest toward the predicted type: used as the evidence span. */
    public int[] typeEvidence(String text, String label) {
        int c = java.util.Arrays.asList(type.classes).indexOf(label);
        if (c < 0) return null;
        Map<Integer, Float> x = featurizer.transform(text);
        int bestStart = -1, bestEnd = -1;
        double best = 0;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\S+").matcher(text);
        while (m.find()) {
            double s = 0;
            for (String g : featurizer.ngrams(m.group())) {
                Integer idx = featurizer.vocab().get(g);
                if (idx != null && x.containsKey(idx)) s += type.contribution(c, idx, x.get(idx));
            }
            if (s > best) { best = s; bestStart = m.start(); bestEnd = m.end(); }
        }
        return bestStart < 0 ? null : new int[]{bestStart, bestEnd};
    }

    public String runtime() { return typeOnnx != null && severityOnnx != null ? "onnx" : "java-lr"; }

    public String version() { return version; }

    public TfidfFeaturizer featurizer() { return featurizer; }
}
