package com.example.dispatch.sim;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;

import java.util.ArrayList;
import java.util.List;

/** The 12 seeded units, stationed at real hospitals, fire stations and police stations (OSM coordinates). */
public final class Fleet {
    private Fleet() {}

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
