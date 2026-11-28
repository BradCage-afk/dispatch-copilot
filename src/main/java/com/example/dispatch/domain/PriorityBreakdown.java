package com.example.dispatch.domain;

import java.util.List;

public record PriorityBreakdown(double score, PriorityLabel label, List<PriorityFactor> factors) {}
