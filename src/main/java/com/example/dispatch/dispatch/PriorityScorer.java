package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.PriorityBreakdown;
import com.example.dispatch.domain.PriorityFactor;
import com.example.dispatch.domain.PriorityLabel;
import com.example.dispatch.domain.Vulnerable;

import java.util.ArrayList;
import java.util.List;

/**
 * Transparent weighted priority score in [0, 100]:
 * score = 100 * sum(weight_i * raw_i), each raw_i normalized to [0, 1], plus a surge escalation bonus.
 * Every term is returned so the UI can show why an incident ranks where it does.
 */
public final class PriorityScorer {
    public static final double W_SEVERITY = 0.45, W_PEOPLE = 0.15, W_HAZARDS = 0.15, W_VULNERABLE = 0.10,
            W_WAITING = 0.05, W_CONFIDENCE = 0.05, W_CORROBORATION = 0.05;
    public static final double SURGE_BONUS = 10;
    /** Waiting time at which the waiting factor saturates. */
    public static final double WAIT_SATURATION_MIN = 20;

    public PriorityBreakdown score(Incident i, long now) {
        List<PriorityFactor> f = new ArrayList<>();
        double sev = (i.severity - 1) / 4.0;
        f.add(term("severity", sev, W_SEVERITY, "severity " + i.severity + "/5"));
        double people = Math.min(1, log2(1 + i.people) / log2(21));
        f.add(term("people", people, W_PEOPLE, i.people + (i.people == 1 ? " person" : " people") + " at risk"));
        double hz = Math.min(1, i.hazards.stream().mapToDouble(h -> h.weight).sum());
        f.add(term("hazards", hz, W_HAZARDS, i.hazards.isEmpty() ? "no hazards reported" : names(i.hazards)));
        double vul = Math.min(1, i.vulnerable.stream().mapToDouble(v -> v.weight).sum());
        f.add(term("vulnerable", vul, W_VULNERABLE, i.vulnerable.isEmpty() ? "none reported" : namesV(i.vulnerable)));
        double waitMin = Math.max(0, (now - i.createdAt) / 60_000.0);
        boolean waiting = i.firstArrivalAt == null;
        double wait = waiting ? Math.min(1, waitMin / WAIT_SATURATION_MIN) : 0;
        f.add(term("waiting", wait, W_WAITING, waiting ? String.format("waiting %.0f min", waitMin) : "units on scene"));
        double conf = Math.max(0, Math.min(1, i.extractionConfidence));
        f.add(term("confidence", conf, W_CONFIDENCE, String.format("extraction confidence %.2f", conf)));
        double corr = Math.min(1, (i.reportCount - 1) / 3.0);
        f.add(term("corroboration", corr, W_CORROBORATION, i.reportCount + (i.reportCount == 1 ? " report" : " reports")));
        double total = f.stream().mapToDouble(PriorityFactor::contribution).sum();
        if (i.surgeCluster != null) {
            f.add(new PriorityFactor("surge", 1, 0, SURGE_BONUS, "part of surge cluster " + i.surgeCluster));
            total += SURGE_BONUS;
        }
        total = Math.max(0, Math.min(100, total));
        total = Math.round(total * 10) / 10.0;
        return new PriorityBreakdown(total, PriorityLabel.of(total), f);
    }

    /** Applies the score to the incident in place. */
    public void apply(Incident i, long now) {
        PriorityBreakdown b = score(i, now);
        i.priorityScore = b.score();
        i.priorityLabel = b.label();
        i.factors = b.factors();
    }

    private static PriorityFactor term(String name, double raw, double weight, String why) {
        double r = Math.round(raw * 1000) / 1000.0;
        return new PriorityFactor(name, r, weight, Math.round(raw * weight * 1000) / 10.0, why);
    }

    private static double log2(double x) { return Math.log(x) / Math.log(2); }

    private static String names(java.util.Set<Hazard> s) {
        return String.join(", ", s.stream().map(h -> h.name().toLowerCase()).toList());
    }

    private static String namesV(java.util.Set<Vulnerable> s) {
        return String.join(", ", s.stream().map(v -> v.name().toLowerCase()).toList());
    }
}
