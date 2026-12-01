package com.example.dispatch.dispatch;

import com.example.dispatch.TestData;
import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.IncidentType;
import com.example.dispatch.domain.UnitType;
import com.example.dispatch.sim.Fleet;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.*;

class UnitRequirementsTest {
    static Set<UnitType> types(String fleet) { return Fleet.of(fleet, 0).stream().map(u -> u.type).collect(Collectors.toCollection(() -> EnumSet.noneOf(UnitType.class))); }

    Incident inc(IncidentType t, int sev, Hazard... hz) {
        Incident i = TestData.incident(t, sev, 12.95, 77.6);
        for (Hazard h : hz) i.hazards.add(h);
        return i;
    }

    @Test void classicFleetsNeverAskForSpecialists() {
        for (String f : List.of(Fleet.COMPACT, Fleet.CITY)) {
            Set<UnitType> fleet = types(f);
            for (IncidentType t : IncidentType.values()) for (int s = 1; s <= 5; s++) {
                for (UnitType need : UnitRequirements.of(inc(t, s, Hazard.FLOODING, Hazard.TRAPPED), fleet)) {
                    assertTrue(fleet.contains(need), f + " fleet asked for " + need);
                }
            }
        }
    }

    @Test void metroFleetUsesBikesAndRescueTeams() {
        Set<UnitType> m = types(Fleet.METRO);
        assertEquals(39, Fleet.metro(0).size());
        assertEquals(List.of(UnitType.BIKE_AMBULANCE), UnitRequirements.of(inc(IncidentType.MEDICAL, 2), m), "minor medical: bike only");
        assertTrue(UnitRequirements.of(inc(IncidentType.MEDICAL, 4), m).containsAll(List.of(UnitType.BIKE_AMBULANCE, UnitType.AMBULANCE)));
        assertEquals(UnitType.RESCUE_TEAM, UnitRequirements.of(inc(IncidentType.RESCUE, 4), m).get(0));
        assertTrue(UnitRequirements.of(inc(IncidentType.ACCIDENT, 3, Hazard.FLOODING), m).contains(UnitType.RESCUE_TEAM));
        assertFalse(UnitRequirements.of(inc(IncidentType.ACCIDENT, 2, Hazard.FLOODING), m).contains(UnitType.RESCUE_TEAM));
    }

    @Test void bikesAreFasterInRushHour() {
        assertTrue(UnitType.BIKE_AMBULANCE.travelFactor(true) < UnitType.AMBULANCE.travelFactor(true));
        assertTrue(UnitType.RESCUE_TEAM.travelFactor(false) > UnitType.AMBULANCE.travelFactor(false));
    }
}
