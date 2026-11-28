package com.example.dispatch.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.InputStream;

import static org.junit.jupiter.api.Assertions.*;

/** Java inference (pure-Java LR and ONNX Runtime) must reproduce the Python training probabilities. */
class MlParityTest {
    @Test
    void javaFeaturesAndBothRuntimesMatchPython() throws Exception {
        JsonNode root;
        try (InputStream in = getClass().getResourceAsStream("/ml_parity.json")) { root = new ObjectMapper().readTree(in); }
        MlModel java = MlModel.loadBundled(false);
        MlModel onnx = MlModel.loadBundled(true);
        assertNotNull(java, "model bundled");
        assertEquals("java-lr", java.runtime());
        System.out.println("ONNX runtime available: " + onnx.runtime());
        double worst = 0;
        for (JsonNode c : root.get("cases")) {
            String text = c.get("text").asText();
            for (MlModel m : new MlModel[]{java, onnx}) {
                double[] t = m.predictType(text).probabilities(), s = m.predictSeverity(text).probabilities();
                for (int k = 0; k < t.length; k++) worst = Math.max(worst, Math.abs(t[k] - c.get("type").get(k).asDouble()));
                for (int k = 0; k < s.length; k++) worst = Math.max(worst, Math.abs(s[k] - c.get("severity").get(k).asDouble()));
            }
        }
        System.out.printf("max |p_java - p_python| = %.2e over %d cases%n", worst, root.get("cases").size());
        assertTrue(worst < 1e-4, "probabilities diverge: " + worst);
    }
}
