package com.example.dispatch.ml;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.extraction.Extractor;
import com.example.dispatch.extraction.RuleBasedExtractor;
import com.example.dispatch.extraction.Summaries;
import com.example.dispatch.extraction.Text;

/**
 * Hybrid extractor: the trained model predicts incident type and severity (the fields where code-mixed wording
 * varies most); hazards, people, vulnerable groups and the location phrase come from the rule-based extractor.
 */
public final class MlExtractor implements Extractor {
    private final MlModel model;
    private final RuleBasedExtractor rules = new RuleBasedExtractor();

    public MlExtractor(MlModel model) { this.model = model; }

    @Override public String name() { return "ml"; }

    @Override public boolean available() { return model != null; }

    public MlModel model() { return model; }

    @Override
    public Extraction extract(String raw) {
        String text = Text.canonical(raw);
        Extraction base = rules.extract(text);
        MlModel.Prediction t = model.predictType(text);
        MlModel.Prediction s = model.predictSeverity(text);
        IncidentType type = IncidentType.valueOf(t.label());
        int[] ev = model.typeEvidence(text, t.label());
        Field<IncidentType> typeField = ev == null ? Field.inferred(type, t.confidence())
                : Field.of(type, t.confidence(), text.substring(ev[0], ev[1]), ev[0], ev[1]);
        int sev = Integer.parseInt(s.label());
        Field<Integer> sevField = Field.inferred(sev, s.confidence());
        String summary = Summaries.build(type, sev, base.people().value(), base.hazardValues(), base.vulnerableValues(),
                base.location().value());
        return new Extraction(typeField, sevField, base.people(), base.hazards(), base.vulnerable(), base.location(),
                summary, base.language(), name());
    }
}
