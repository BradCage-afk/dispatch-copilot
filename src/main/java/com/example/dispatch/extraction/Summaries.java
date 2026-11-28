package com.example.dispatch.extraction;

import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.Vulnerable;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/** One-line English summary built from the structured fields (works for every input language). */
public final class Summaries {
    private Summaries() {}

    private static final String[] SEVERITY = {"", "Minor", "Moderate", "Serious", "Major", "Very severe"};

    public static String build(IncidentType type, int severity, int people, List<Hazard> hazards,
                               List<Vulnerable> vulnerable, String location) {
        StringBuilder sb = new StringBuilder();
        sb.append(SEVERITY[Math.max(1, Math.min(5, severity))]).append(' ').append(noun(type));
        if (location != null && !location.isBlank()) {
            String l = location.strip();
            boolean relational = l.matches("(?i)^(near|opposite|behind|next to|at|in|on)\\b.*");
            sb.append(relational ? " " + Character.toLowerCase(l.charAt(0)) + l.substring(1) : " at " + l);
        }
        if (!hazards.isEmpty()) sb.append(": ").append(hazards.stream()
                .map(h -> h.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", ")));
        sb.append(hazards.isEmpty() ? ", " : "; ").append(people == 1 ? "1 person" : people + " people");
        if (!vulnerable.isEmpty()) sb.append(" incl. ").append(vulnerable.stream()
                .map(v -> v.name().toLowerCase(Locale.ROOT)).collect(Collectors.joining(", ")));
        String s = sb.toString();
        return s.length() > 290 ? s.substring(0, 290) : s;
    }

    private static String noun(IncidentType t) {
        return switch (t) {
            case FIRE -> "fire";
            case MEDICAL -> "medical emergency";
            case ACCIDENT -> "road accident";
            case CRIME -> "crime in progress";
            case RESCUE -> "rescue";
            case OTHER -> "incident";
        };
    }
}
