package com.example.dispatch.ml;

import com.example.dispatch.domain.Extraction;
import com.example.dispatch.domain.Field;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.extraction.Extractor;
import com.example.dispatch.extraction.RuleBasedExtractor;
import com.example.dispatch.extraction.Summaries;
import com.example.dispatch.extraction.Text;

/**
 * Hybrid extractor: the trained model predicts incident type and severity (the fields where code-mixed wording
 * varies most); hazards, people, vulnerable groups and the location phrase come from the rule-based extractor.
 * When the model's type confidence is low and the rules found an explicit keyword, the keyword wins.
 * Safety floor: a reported life threat (trapped, unconscious, weapon) sets severity to at least 4.
 */
public final class MlExtractor implements Extractor {
    /** Below this model confidence, keyword evidence from the rules decides the type (chosen on the validation set). */
    public static final double DEFAULT_RULES_OVERRIDE_BELOW = Double.parseDouble(System.getProperty("ml.override", "0.6"));

    static final java.util.Set<Hazard> LIFE_THREATS = java.util.EnumSet.of(Hazard.TRAPPED, Hazard.UNCONSCIOUS, Hazard.WEAPON);

    private final MlModel model;
    private final RuleBasedExtractor rules = new RuleBasedExtractor();
    private final double overrideBelow;
    private final boolean safetyFloor;

    public MlExtractor(MlModel model) { this(model, DEFAULT_RULES_OVERRIDE_BELOW, true); }

    public MlExtractor(MlModel model, double overrideBelow) { this(model, overrideBelow, true); }

    public MlExtractor(MlModel model, double overrideBelow, boolean safetyFloor) {
        this.model = model;
        this.overrideBelow = overrideBelow;
        this.safetyFloor = safetyFloor;
    }

    @Override public String name() { return safetyFloor ? "ml" : "ml-raw"; }

    @Override public boolean available() { return model != null; }

    public MlModel model() { return model; }

    @Override
    public Extraction extract(String raw) {
        String text = Text.canonical(raw);
        Extraction base = rules.extract(text);
        MlModel.Prediction t = model.predictType(text);
        MlModel.Prediction s = model.predictSeverity(text);
        IncidentType type = IncidentType.valueOf(t.label());
        Field<IncidentType> typeField;
        if (t.confidence() < overrideBelow && base.type().start() >= 0 && base.type().confidence() >= 0.6) {
            typeField = base.type();      // unsure model, explicit keyword evidence: trust the keyword
        } else {
            int[] ev = model.typeEvidence(text, t.label());
            typeField = ev == null ? Field.inferred(type, t.confidence())
                    : Field.of(type, t.confidence(), text.substring(ev[0], ev[1]), ev[0], ev[1]);
        }
        type = typeField.value();
        int sev = Integer.parseInt(s.label());
        Field<Integer> sevField = Field.inferred(sev, s.confidence());
        // Safety floor: a reported life threat means severity 4 or more, whatever the wording suggests.
        for (Field<Hazard> h : base.hazards()) {
            if (safetyFloor && sev < 4 && LIFE_THREATS.contains(h.value())) {
                sev = 4;
                sevField = Field.of(4, Math.max(0.6, h.confidence() * 0.9), h.evidence(), h.start(), h.end());
            }
        }
        String summary = Summaries.build(type, sev, base.people().value(), base.hazardValues(), base.vulnerableValues(),
                base.location().value());
        return new Extraction(typeField, sevField, base.people(), base.hazards(), base.vulnerable(), base.location(),
                summary, base.language(), name());
    }
}
