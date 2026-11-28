package com.example.dispatch.domain;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/** Mutable incident aggregate. Owned by the dispatch engine; persisted through IncidentDao. */
public class Incident {
    public long id;
    public String sourceKey;
    public IncidentType type;
    public int severity;
    public int people;
    public Set<Hazard> hazards = EnumSet.noneOf(Hazard.class);
    public Set<Vulnerable> vulnerable = EnumSet.noneOf(Vulnerable.class);
    public String summary;
    public String locationPhrase;
    public String placeId;
    public String locationName;
    public GeoPoint point;
    public double locConfidence;
    public int uncertaintyM;
    public double priorityScore;
    public PriorityLabel priorityLabel = PriorityLabel.LOW;
    public List<PriorityFactor> factors = new ArrayList<>();
    public IncidentStatus status = IncidentStatus.NEW;
    public String language;
    public String extractor;
    public String extractionJson = "{}";
    public String originalText;
    public double extractionConfidence;
    public int reportCount = 1;
    public String surgeCluster;
    public boolean requeued;
    public long createdAt;
    public Long assignedAt;
    public Long firstArrivalAt;
    public Long resolvedAt;

    public boolean open() { return status.open(); }

    public Incident copy() {
        Incident c = new Incident();
        c.id = id; c.sourceKey = sourceKey; c.type = type; c.severity = severity; c.people = people;
        c.hazards = hazards.isEmpty() ? EnumSet.noneOf(Hazard.class) : EnumSet.copyOf(hazards);
        c.vulnerable = vulnerable.isEmpty() ? EnumSet.noneOf(Vulnerable.class) : EnumSet.copyOf(vulnerable);
        c.summary = summary; c.locationPhrase = locationPhrase; c.placeId = placeId; c.locationName = locationName;
        c.point = point; c.locConfidence = locConfidence; c.uncertaintyM = uncertaintyM;
        c.priorityScore = priorityScore; c.priorityLabel = priorityLabel; c.factors = new ArrayList<>(factors);
        c.status = status; c.language = language; c.extractor = extractor; c.extractionJson = extractionJson;
        c.originalText = originalText; c.extractionConfidence = extractionConfidence; c.reportCount = reportCount;
        c.surgeCluster = surgeCluster; c.requeued = requeued; c.createdAt = createdAt; c.assignedAt = assignedAt;
        c.firstArrivalAt = firstArrivalAt; c.resolvedAt = resolvedAt;
        return c;
    }
}
