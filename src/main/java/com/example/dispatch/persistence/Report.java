package com.example.dispatch.persistence;

public record Report(long id, long incidentId, String text, String language, double lat, double lon,
                     boolean primary, long receivedAt) {}
