package com.example.dispatch.extraction;

import com.example.dispatch.domain.Extraction;

import java.util.ArrayList;
import java.util.List;

/**
 * Picks the extractor by mode ("auto", "rules", "ml", "llm"). In auto mode the order is LLM (if a key is set),
 * then the trained ML model, then rules. Any failure falls through to the next one; rules never fail.
 */
public final class ExtractorSelector {
    private final List<Extractor> chain;
    private final String mode;
    private volatile String lastUsed = "none";

    public ExtractorSelector(String mode, Extractor llm, Extractor ml, Extractor rules) {
        this.mode = mode;
        List<Extractor> c = new ArrayList<>();
        switch (mode) {
            case "rules" -> c.add(rules);
            case "ml" -> { add(c, ml); c.add(rules); }
            case "llm" -> { add(c, llm); add(c, ml); c.add(rules); }
            default -> { add(c, llm); add(c, ml); c.add(rules); }
        }
        this.chain = c;
    }

    private static void add(List<Extractor> c, Extractor e) {
        if (e != null) c.add(e);
    }

    public Extraction extract(String text) {
        for (Extractor e : chain) {
            if (!e.available()) continue;
            try {
                Extraction x = e.extract(text);
                lastUsed = e.name();
                return x;
            } catch (RuntimeException ex) {
                // fall through to the next extractor
            }
        }
        throw new IllegalStateException("no extractor available");
    }

    /** The extractor that would run now. */
    public String active() {
        for (Extractor e : chain) if (e.available()) return e.name();
        return "none";
    }

    public String lastUsed() { return lastUsed; }

    public String mode() { return mode; }

    public List<String> chain() { return chain.stream().map(Extractor::name).toList(); }
}
