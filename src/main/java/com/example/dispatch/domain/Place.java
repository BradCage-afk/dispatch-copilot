package com.example.dispatch.domain;

import java.util.List;

public record Place(String id, String name, String kind, GeoPoint point, List<String> aliases) {}
