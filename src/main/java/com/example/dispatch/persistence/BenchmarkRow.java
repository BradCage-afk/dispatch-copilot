package com.example.dispatch.persistence;

public record BenchmarkRow(String runLabel, String strategy, boolean prepositioning, long seed, int nIncidents,
                           String metric, double value, long createdAt) {}
