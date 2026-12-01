package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.UnitType;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Which unit types an incident needs, by type, severity and hazards. Specialist types (bike ambulances, SDRF rescue
 * teams) are only asked for when the fleet has them, so the 12- and 26-unit fleets behave exactly as before.
 */
public final class UnitRequirements {
    private UnitRequirements() {}

    static final Set<UnitType> CLASSIC = EnumSet.of(UnitType.AMBULANCE, UnitType.FIRE_ENGINE, UnitType.POLICE);

    /** Requirements for a fleet of ambulances, fire engines and police only. */
    public static List<UnitType> of(Incident i) { return of(i, CLASSIC); }

    public static List<UnitType> of(Incident i, Set<UnitType> fleet) {
        boolean bikes = fleet.contains(UnitType.BIKE_AMBULANCE), rescue = fleet.contains(UnitType.RESCUE_TEAM);
        List<UnitType> need = new ArrayList<>();
        int s = i.severity;
        switch (i.type) {
            case FIRE -> {
                need.add(UnitType.FIRE_ENGINE);
                if (s >= 5) need.add(UnitType.FIRE_ENGINE);
                if (s >= 4 || i.hazards.contains(Hazard.TRAPPED)) need.add(UnitType.AMBULANCE);
            }
            case MEDICAL -> {
                if (bikes && s <= 2 && i.hazards.isEmpty()) {
                    need.add(UnitType.BIKE_AMBULANCE);            // minor: a bike responder treats on the spot
                } else {
                    if (bikes && s >= 3) need.add(UnitType.BIKE_AMBULANCE);   // first responder ahead of the ambulance
                    need.add(UnitType.AMBULANCE);
                    if (i.people >= 4) need.add(UnitType.AMBULANCE);
                }
            }
            case ACCIDENT -> {
                if (bikes && s >= 3) need.add(UnitType.BIKE_AMBULANCE);
                need.add(UnitType.AMBULANCE);
                if (s >= 3) need.add(UnitType.POLICE);
                if (i.people >= 4) need.add(UnitType.AMBULANCE);
                if (i.hazards.contains(Hazard.TRAPPED) || i.hazards.contains(Hazard.FIRE)) need.add(UnitType.FIRE_ENGINE);
            }
            case CRIME -> {
                need.add(UnitType.POLICE);
                if (i.hazards.contains(Hazard.WEAPON) && s >= 4) need.add(UnitType.POLICE);
                if (i.hazards.contains(Hazard.BLEEDING) || i.hazards.contains(Hazard.UNCONSCIOUS)) need.add(UnitType.AMBULANCE);
            }
            case RESCUE -> {
                need.add(rescue ? UnitType.RESCUE_TEAM : UnitType.FIRE_ENGINE);
                if (s >= 3) need.add(UnitType.AMBULANCE);
            }
            case OTHER -> need.add(UnitType.POLICE);
        }
        // Serious flooding needs the specialists whatever the incident type.
        if (rescue && s >= 3 && i.hazards.contains(Hazard.FLOODING) && !need.contains(UnitType.RESCUE_TEAM)) {
            need.add(UnitType.RESCUE_TEAM);
        }
        return need;
    }
}
