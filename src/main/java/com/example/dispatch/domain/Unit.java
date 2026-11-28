package com.example.dispatch.domain;

/** Mutable response unit. Owned by the dispatch engine; persisted through UnitDao. */
public class Unit {
    public String id;
    public UnitType type;
    public UnitStatus status = UnitStatus.AVAILABLE;
    public GeoPoint position;
    public String homeName;
    public GeoPoint home;
    /** Standby post chosen by the pre-positioning optimizer (null = home station). */
    public GeoPoint post;
    public boolean mutualAid;
    public Long incidentId;
    public long statusSince;
    public long updatedAt;

    public Unit() {}

    public Unit(String id, UnitType type, String homeName, GeoPoint home) {
        this.id = id; this.type = type; this.homeName = homeName; this.home = home; this.position = home;
    }

    public GeoPoint base() { return post != null ? post : home; }

    public Unit copy() {
        Unit u = new Unit(id, type, homeName, home);
        u.status = status; u.position = position; u.post = post; u.mutualAid = mutualAid;
        u.incidentId = incidentId; u.statusSince = statusSince; u.updatedAt = updatedAt;
        return u;
    }
}
