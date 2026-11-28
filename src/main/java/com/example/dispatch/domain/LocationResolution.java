package com.example.dispatch.domain;

/** Result of geocoding a location phrase: a best guess plus how sure we are. */
public record LocationResolution(String placeId, String name, GeoPoint point, double confidence,
                                 int uncertaintyM, Relation relation, String matched) {}
