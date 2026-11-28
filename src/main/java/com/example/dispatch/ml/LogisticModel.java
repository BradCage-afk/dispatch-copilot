package com.example.dispatch.ml;

import java.util.Map;

/** Multinomial logistic regression: softmax(W x + b), evaluated on a sparse input. */
public final class LogisticModel {
    final String[] classes;
    final float[][] coef;
    final float[] intercept;

    public LogisticModel(String[] classes, float[][] coef, float[] intercept) {
        this.classes = classes;
        this.coef = coef;
        this.intercept = intercept;
    }

    public double[] probabilities(Map<Integer, Float> x) {
        int k = classes.length;
        double[] z = new double[k];
        for (int c = 0; c < k; c++) {
            double s = intercept[c];
            for (Map.Entry<Integer, Float> e : x.entrySet()) s += coef[c][e.getKey()] * e.getValue();
            z[c] = s;
        }
        return softmax(z);
    }

    static double[] softmax(double[] z) {
        double max = Double.NEGATIVE_INFINITY;
        for (double v : z) max = Math.max(max, v);
        double sum = 0;
        double[] p = new double[z.length];
        for (int i = 0; i < z.length; i++) { p[i] = Math.exp(z[i] - max); sum += p[i]; }
        for (int i = 0; i < z.length; i++) p[i] /= sum;
        return p;
    }

    public String[] classes() { return classes; }

    /** Contribution of each feature to class c (for evidence spans). */
    public double contribution(int c, int feature, float value) { return coef[c][feature] * value; }
}
