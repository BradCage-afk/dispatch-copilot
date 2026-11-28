package com.example.dispatch.extraction;

import com.example.dispatch.domain.Extraction;

/** Turns a caller's message into structured fields with confidence and evidence. */
public interface Extractor {
    String name();

    boolean available();

    Extraction extract(String text);
}
