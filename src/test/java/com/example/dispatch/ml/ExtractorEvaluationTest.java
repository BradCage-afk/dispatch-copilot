package com.example.dispatch.ml;

import com.example.dispatch.extraction.RuleBasedExtractor;
import com.example.dispatch.geo.Gazetteer;
import com.example.dispatch.geo.Geocoder;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/** Prints the extractor evaluation summary on the held-out synthetic test set (README numbers come from here). */
class ExtractorEvaluationTest {
    @Test
    void printEvaluationSummary() {
        List<ExtractorEvaluator.Row> rows = ExtractorEvaluator.heldOut();
        assertTrue(rows.size() >= 100);
        Geocoder g = new Geocoder(new Gazetteer(Gazetteer.loadBundled()));
        System.out.printf("%nExtractor evaluation on the held-out synthetic set (%d messages, unseen phrasings)%n", rows.size());
        System.out.printf("%-8s %9s %9s %9s %9s %10s %9s %8s%n", "model", "type acc", "type F1", "sev acc", "sev F1", "sev ±1", "loc top1", "ms/msg");
        MlModel model = MlModel.loadBundled(true);
        for (var ex : List.of(new RuleBasedExtractor(), new MlExtractor(model, MlExtractor.DEFAULT_RULES_OVERRIDE_BELOW, false), new MlExtractor(model))) {
            Map<String, Object> m = ExtractorEvaluator.evaluate(ex, rows, g, 0);
            System.out.printf("%-8s %9.3f %9.3f %9.3f %9.3f %10.3f %9.3f %8.2f%n", m.get("extractor"), m.get("type_accuracy"),
                    m.get("type_macro_f1"), m.get("severity_accuracy"), m.get("severity_macro_f1"), m.get("severity_within_one"),
                    m.get("location_top1"), m.get("ms_per_message"));
            System.out.println("         type accuracy by language: " + m.get("type_accuracy_by_language"));
            assertTrue((double) m.get("type_accuracy") > 0.5);
        }
    }
}
