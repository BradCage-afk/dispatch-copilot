package com.example.dispatch.dispatch;

import com.example.dispatch.TestData;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.PriorityBreakdown;
import com.example.dispatch.domain.PriorityFactor;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Vulnerable;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PriorityScorerTest {
    final PriorityScorer s = new PriorityScorer();

    double score(Incident i, long now) { return s.score(i, now).score(); }

    @Test void monotoneInEveryInput() {
        Incident i = TestData.incident(IncidentType.MEDICAL, 1, 12.9, 77.6);
        double prev = -1;
        for (int sev = 1; sev <= 5; sev++) { i.severity = sev; double v = score(i, 0); assertTrue(v > prev); prev = v; }
        prev = -1;
        for (int p : new int[]{0, 1, 2, 5, 10, 20, 50}) { i.people = p; double v = score(i, 0); assertTrue(v >= prev); prev = v; }
        prev = score(i, 0);
        for (Hazard h : Hazard.values()) { i.hazards.add(h); double v = score(i, 0); assertTrue(v >= prev); prev = v; }
        prev = score(i, 0);
        for (Vulnerable v : Vulnerable.values()) { i.vulnerable.add(v); double x = score(i, 0); assertTrue(x >= prev); prev = x; }
        prev = -1;
        for (long t = 0; t <= 30 * 60_000; t += 60_000) { double v = score(i, t); assertTrue(v >= prev); prev = v; }
        prev = -1;
        for (int r = 1; r <= 5; r++) { i.reportCount = r; double v = score(i, 0); assertTrue(v >= prev); prev = v; }
    }

    @Test void breakdownSumsToScoreAndLabelsFollowThresholds() {
        Incident i = TestData.incident(IncidentType.FIRE, 5, 12.9, 77.6);
        i.people = 4;
        i.hazards.add(Hazard.TRAPPED);
        i.hazards.add(Hazard.FIRE);
        PriorityBreakdown b = s.score(i, 0);
        double sum = b.factors().stream().mapToDouble(PriorityFactor::contribution).sum();
        assertEquals(b.score(), Math.min(100, sum), 0.2);
        assertEquals(PriorityLabel.CRITICAL, b.label());
        assertEquals(PriorityLabel.LOW, PriorityLabel.of(10));
        assertEquals(PriorityLabel.MEDIUM, PriorityLabel.of(30));
        assertEquals(PriorityLabel.HIGH, PriorityLabel.of(50));
    }

    @Test void surgeAddsBonusAndScoreIsCapped() {
        Incident i = TestData.incident(IncidentType.RESCUE, 5, 12.9, 77.6);
        for (Hazard h : Hazard.values()) i.hazards.add(h);
        for (Vulnerable v : Vulnerable.values()) i.vulnerable.add(v);
        i.people = 100; i.reportCount = 10;
        double before = score(i, 3_600_000);
        i.surgeCluster = "S-1";
        assertTrue(score(i, 3_600_000) >= before);
        assertTrue(score(i, 3_600_000) <= 100);
    }
}
