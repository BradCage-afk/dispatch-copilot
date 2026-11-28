package com.example.dispatch.persistence;

public record Snapshot(long at, String unitId, double lat, double lon, String status) {}
