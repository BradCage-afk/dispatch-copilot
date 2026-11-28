package com.example.dispatch.ml;

import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtSession;

import java.io.InputStream;
import java.util.Map;

/**
 * Runs an exported scikit-learn classifier with ONNX Runtime. Input "input" is a float [1, V] TF-IDF row; the
 * model was exported with zipmap disabled, so output 1 is a [1, K] probability tensor.
 */
public final class OnnxClassifier implements AutoCloseable {
    private final OrtEnvironment env;
    private final OrtSession session;
    private final String inputName;

    private OnnxClassifier(OrtEnvironment env, OrtSession session) throws Exception {
        this.env = env;
        this.session = session;
        this.inputName = session.getInputNames().iterator().next();
    }

    /** Returns null when the model resource is missing or the native runtime cannot load. */
    public static OnnxClassifier load(String resource) {
        try (InputStream in = OnnxClassifier.class.getResourceAsStream(resource)) {
            if (in == null) return null;
            OrtEnvironment env = OrtEnvironment.getEnvironment();
            return new OnnxClassifier(env, env.createSession(in.readAllBytes(), new OrtSession.SessionOptions()));
        } catch (Throwable t) {   // UnsatisfiedLinkError on platforms without the native library
            return null;
        }
    }

    public synchronized double[] probabilities(float[] row) throws Exception {
        try (OnnxTensor t = OnnxTensor.createTensor(env, new float[][]{row});
             OrtSession.Result r = session.run(Map.of(inputName, t))) {
            float[][] p = (float[][]) r.get(1).getValue();
            double[] out = new double[p[0].length];
            for (int i = 0; i < out.length; i++) out[i] = p[0][i];
            return out;
        }
    }

    @Override
    public void close() throws Exception { session.close(); }
}
