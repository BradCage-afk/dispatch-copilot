package com.example.dispatch.ml;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Chooses the rules-override threshold on the validation split (never on the test split). */
class OverrideThresholdOnValidation {
    @Test
    void sweep() throws Exception {
        Path val = Path.of("ml/data/val.jsonl");
        Assumptions.assumeTrue(Files.exists(val), "run ml/train.sh first");
        ObjectMapper om = new ObjectMapper();
        List<ExtractorEvaluator.Row> rows = new ArrayList<>();
        for (String l : Files.readAllLines(val)) {
            if (l.isBlank()) continue;
            JsonNode n = om.readTree(l);
            rows.add(new ExtractorEvaluator.Row(n.get("text").asText(), n.get("type").asText(), n.get("severity").asInt(), n.get("lang").asText(), null));
        }
        MlModel m = MlModel.loadBundled(false);
        for (double th : new double[]{0, 0.5, 0.6, 0.7, 0.8, 0.9, 1.01}) {
            Map<String, Object> r = ExtractorEvaluator.evaluate(new MlExtractor(m, th), rows, null, 0);
            System.out.printf("validation  override<%.2f  type acc %.4f  macro-F1 %.4f%n", th, r.get("type_accuracy"), r.get("type_macro_f1"));
        }
    }
}
