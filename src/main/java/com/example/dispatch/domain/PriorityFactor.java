package com.example.dispatch.domain;

/** One term of the transparent priority formula: contribution = weight * raw * 100. */
public record PriorityFactor(String factor, double raw, double weight, double contribution, String explanation) {}
