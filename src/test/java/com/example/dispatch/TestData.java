package com.example.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityLabel;

import java.util.EnumSet;

/** Builders shared by tests. */
public final class TestData {
    private TestData() {}

    public static Incident incident(IncidentType t, int sev, double lat, double lon) {
        Incident i = new Incident();
        i.type = t;
        i.severity = sev;
        i.people = 1;
        i.hazards = EnumSet.noneOf(Hazard.class);
        i.summary = "test " + t;
        i.locationName = "test";
        i.point = new GeoPoint(lat, lon);
        i.locConfidence = 0.8;
        i.uncertaintyM = 200;
        i.priorityScore = 50;
        i.priorityLabel = PriorityLabel.HIGH;
        i.language = "English";
        i.extractor = "test";
        i.originalText = "test";
        i.extractionConfidence = 0.8;
        return i;
    }
}
