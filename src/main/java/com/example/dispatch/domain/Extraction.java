package com.example.dispatch.domain;

import java.util.List;

/** Structured output of an extractor. Every field carries confidence and evidence. */
public record Extraction(
        Field<IncidentType> type,
        Field<Integer> severity,
        Field<Integer> people,
        List<Field<Hazard>> hazards,
        List<Field<Vulnerable>> vulnerable,
        Field<String> location,
        String summary,
        LanguageInfo language,
        String extractor) {

    public double meanConfidence() {
        double s = type.confidence() + severity.confidence() + people.confidence()
                + (location.value() == null ? 0.2 : location.confidence());
        return s / 4.0;
    }

    public List<Hazard> hazardValues() { return hazards.stream().map(Field::value).toList(); }

    public List<Vulnerable> vulnerableValues() { return vulnerable.stream().map(Field::value).toList(); }
}
