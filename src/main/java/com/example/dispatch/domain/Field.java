package com.example.dispatch.domain;

/** An extracted value with its confidence and the text span that justified it. */
public record Field<T>(T value, double confidence, String evidence, int start, int end) {
    public static <T> Field<T> of(T value, double confidence, String evidence, int start, int end) {
        return new Field<>(value, Math.max(0, Math.min(1, confidence)), evidence, start, end);
    }

    public static <T> Field<T> inferred(T value, double confidence) {
        return new Field<>(value, confidence, null, -1, -1);
    }
}
