package com.example.dispatch.sim;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;

import java.util.ArrayList;
import java.util.List;

/**
 * Seeded fleets, stationed at real hospitals, fire stations and police stations (OSM coordinates).
 * "compact" is the 12-unit fleet of the original spec; "city" adds 14 more units so every part of the road network has
 * an ambulance within reach; "metro" (default) adds outer-ring stations, bike ambulances and SDRF rescue teams.
 * Each larger fleet starts with exactly the units of the smaller one.
 */
public final class Fleet {
    private Fleet() {}

    public static final String COMPACT = "compact", CITY = "city", METRO = "metro";

    public static List<Unit> of(String name, long now) {
        return switch (name == null ? METRO : name.toLowerCase()) {
            case COMPACT -> seed(now);
            case CITY -> city(now);
            case METRO -> metro(now);
            default -> throw new IllegalArgumentException("unknown fleet " + name + " (use compact, city or metro)");
        };
    }

    public static List<Unit> city(long now) {
        List<Unit> u = seed(now);
        u.add(unit("AMB-06", UnitType.AMBULANCE, "Aster CMI Hospital Hebbal", 13.05453, 77.59187, now));
        u.add(unit("AMB-07", UnitType.AMBULANCE, "Manipal Hospital Whitefield", 12.98807, 77.72864, now));
        u.add(unit("AMB-08", UnitType.AMBULANCE, "Fortis Hospital Bannerghatta Road", 12.89475, 77.59858, now));
        u.add(unit("AMB-09", UnitType.AMBULANCE, "Jayadeva Institute of Cardiology", 12.91853, 77.59927, now));
        u.add(unit("AMB-10", UnitType.AMBULANCE, "Bowring Hospital", 12.98301, 77.60471, now));
        u.add(unit("AMB-11", UnitType.AMBULANCE, "KR Puram ambulance post", 13.00863, 77.69321, now));
        u.add(unit("AMB-12", UnitType.AMBULANCE, "Vijayanagar ambulance post", 12.97073, 77.53773, now));
        u.add(unit("AMB-13", UnitType.AMBULANCE, "Electronic City ambulance post", 12.85651, 77.66352, now));
        u.add(unit("FIRE-05", UnitType.FIRE_ENGINE, "Hebbal Fire Station", 13.04825, 77.61853, now));
        u.add(unit("FIRE-06", UnitType.FIRE_ENGINE, "Peenya Fire Station", 13.02795, 77.52056, now));
        u.add(unit("FIRE-07", UnitType.FIRE_ENGINE, "Banashankari Fire Station", 12.92215, 77.56118, now));
        u.add(unit("POL-04", UnitType.POLICE, "Whitefield Police Station", 12.97544, 77.75115, now));
        u.add(unit("POL-05", UnitType.POLICE, "Vijayanagar Police Station", 12.97073, 77.53773, now));
        u.add(unit("POL-06", UnitType.POLICE, "HSR Layout Police Station", 12.92018, 77.65130, now));
        return u;
    }

    /**
     * The 39-unit metro fleet (default): the city fleet plus outer-ring stations (Yelahanka, Kengeri, Electronic City),
     * six bike-ambulance first responders in the densest areas, and three SDRF rescue teams at flood-prone spots.
     */
    public static List<Unit> metro(long now) {
        List<Unit> u = city(now);
        u.add(unit("AMB-14", UnitType.AMBULANCE, "Yelahanka ambulance post", 13.10070, 77.59635, now));
        u.add(unit("AMB-15", UnitType.AMBULANCE, "Kengeri ambulance post", 12.92297, 77.48429, now));
        u.add(unit("FIRE-08", UnitType.FIRE_ENGINE, "Electronic City fire post", 12.84968, 77.66497, now));
        u.add(unit("POL-07", UnitType.POLICE, "Yelahanka police post", 13.09800, 77.59400, now));
        u.add(unit("BIKE-01", UnitType.BIKE_AMBULANCE, "Bike responder · Majestic", 12.97670, 77.57130, now));
        u.add(unit("BIKE-02", UnitType.BIKE_AMBULANCE, "Bike responder · Koramangala", 12.93574, 77.62408, now));
        u.add(unit("BIKE-03", UnitType.BIKE_AMBULANCE, "Bike responder · Indiranagar", 12.97329, 77.64047, now));
        u.add(unit("BIKE-04", UnitType.BIKE_AMBULANCE, "Bike responder · Whitefield", 12.96964, 77.74974, now));
        u.add(unit("BIKE-05", UnitType.BIKE_AMBULANCE, "Bike responder · Hebbal", 13.03822, 77.59190, now));
        u.add(unit("BIKE-06", UnitType.BIKE_AMBULANCE, "Bike responder · Jayanagar", 12.92927, 77.58242, now));
        u.add(unit("RESC-01", UnitType.RESCUE_TEAM, "SDRF team · Bellandur", 12.92921, 77.67704, now));
        u.add(unit("RESC-02", UnitType.RESCUE_TEAM, "SDRF team · Yeshwanthpur", 13.02327, 77.54988, now));
        u.add(unit("RESC-03", UnitType.RESCUE_TEAM, "SDRF team · Mahadevapura", 12.99124, 77.68973, now));
        return u;
    }

    /** The compact 12-unit fleet. */
    public static List<Unit> seed(long now) {
        List<Unit> u = new ArrayList<>();
        u.add(unit("AMB-01", UnitType.AMBULANCE, "Victoria Hospital", 12.96350, 77.57369, now));
        u.add(unit("AMB-02", UnitType.AMBULANCE, "St. John's Hospital", 12.93059, 77.61862, now));
        u.add(unit("AMB-03", UnitType.AMBULANCE, "Manipal Hospital Old Airport Road", 12.95858, 77.64814, now));
        u.add(unit("AMB-04", UnitType.AMBULANCE, "MS Ramaiah Hospital", 13.02973, 77.56859, now));
        u.add(unit("AMB-05", UnitType.AMBULANCE, "Sakra World Hospital", 12.93231, 77.68525, now));
        u.add(unit("FIRE-01", UnitType.FIRE_ENGINE, "High Grounds Fire Station", 12.98059, 77.57993, now));
        u.add(unit("FIRE-02", UnitType.FIRE_ENGINE, "Jayanagar Fire Station", 12.93382, 77.60029, now));
        u.add(unit("FIRE-03", UnitType.FIRE_ENGINE, "Mahadevapura Fire Station", 12.99847, 77.70236, now));
        u.add(unit("FIRE-04", UnitType.FIRE_ENGINE, "Sarjapur Road Fire Station", 12.91681, 77.67386, now));
        u.add(unit("POL-01", UnitType.POLICE, "Cubbon Park Police Station", 12.97622, 77.59823, now));
        u.add(unit("POL-02", UnitType.POLICE, "Koramangala Police Station", 12.94110, 77.62141, now));
        u.add(unit("POL-03", UnitType.POLICE, "Hebbal Police Station", 13.03862, 77.58962, now));
        return u;
    }

    private static Unit unit(String id, UnitType t, String home, double lat, double lon, long now) {
        Unit u = new Unit(id, t, home, new GeoPoint(lat, lon));
        u.statusSince = now;
        u.updatedAt = now;
        return u;
    }
}
