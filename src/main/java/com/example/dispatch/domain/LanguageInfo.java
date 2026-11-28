package com.example.dispatch.domain;

/**
 * Detected language. {@code primary} is en, hi or kn; {@code script} is Latin, Devanagari, Kannada or Mixed;
 * {@code codeMixed} is true for Hinglish / Kanglish style text.
 */
public record LanguageInfo(String primary, String script, boolean codeMixed) {
    public String label() {
        if (codeMixed) return primary.equals("kn") ? "Kanglish" : primary.equals("hi") ? "Hinglish" : "Mixed";
        return switch (primary) {
            case "hi" -> script.equals("Latin") ? "Hindi (romanized)" : "Hindi";
            case "kn" -> script.equals("Latin") ? "Kannada (romanized)" : "Kannada";
            default -> "English";
        };
    }

    public String code() { return primary + "-" + script + (codeMixed ? "-mix" : ""); }
}
