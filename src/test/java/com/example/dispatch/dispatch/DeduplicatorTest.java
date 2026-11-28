package com.example.dispatch.dispatch;

import com.example.dispatch.TestData;
import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DeduplicatorTest {
    final Deduplicator d = new Deduplicator(300, 20 * 60_000);
    final Incident fire = TestData.incident(IncidentType.FIRE, 4, 12.9175, 77.6228);

    @Test void nearbyCompatibleRecentReportIsADuplicate() {
        GeoPoint near = fire.point.offset(150, 100);
        assertTrue(d.findDuplicate(IncidentType.FIRE, near, 150, 60_000, List.of(fire)).isPresent());
        assertTrue(d.findDuplicate(IncidentType.RESCUE, near, 150, 60_000, List.of(fire)).isPresent(), "rescue~fire");
        assertTrue(d.findDuplicate(IncidentType.OTHER, near, 150, 60_000, List.of(fire)).isPresent());
    }

    @Test void farIncompatibleOrOldReportsAreNew() {
        assertTrue(d.findDuplicate(IncidentType.FIRE, fire.point.offset(1500, 0), 150, 60_000, List.of(fire)).isEmpty());
        assertTrue(d.findDuplicate(IncidentType.CRIME, fire.point, 150, 60_000, List.of(fire)).isEmpty());
        assertTrue(d.findDuplicate(IncidentType.FIRE, fire.point, 150, 30 * 60_000, List.of(fire)).isEmpty());
    }
}
