package com.example.dispatch.persistence;

public record Correction(long id, long incidentId, String field, String oldValue, String newValue,
                         String locationPhrase, String placeId, long at) {}
