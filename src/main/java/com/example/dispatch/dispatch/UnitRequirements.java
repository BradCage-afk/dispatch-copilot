package com.example.dispatch.dispatch;

import com.example.dispatch.domain.Hazard;
import com.example.dispatch.domain.Incident;
import com.example.dispatch.domain.UnitType;

import java.util.ArrayList;
import java.util.List;

/** Which unit types an incident needs, by type, severity and hazards. */
public final class UnitRequirements {
    private UnitRequirements() {}

    public static List<UnitType> of(Incident i) {
        List<UnitType> need = new ArrayList<>();
        int s = i.severity;
        switch (i.type) {
            case FIRE -> {
                need.add(UnitType.FIRE_ENGINE);
                if (s >= 5) need.add(UnitType.FIRE_ENGINE);
                if (s >= 4 || i.hazards.contains(Hazard.TRAPPED)) need.add(UnitType.AMBULANCE);
            }
            case MEDICAL -> {
                need.add(UnitType.AMBULANCE);
                if (i.people >= 4) need.add(UnitType.AMBULANCE);
            }
            case ACCIDENT -> {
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
                need.add(UnitType.FIRE_ENGINE);
                if (s >= 3) need.add(UnitType.AMBULANCE);
            }
            case OTHER -> need.add(UnitType.POLICE);
        }
        return need;
    }
}
