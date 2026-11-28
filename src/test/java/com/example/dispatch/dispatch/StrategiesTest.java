package com.example.dispatch.dispatch;

import com.example.dispatch.domain.GeoPoint;
import com.example.dispatch.domain.Unit;
import com.example.dispatch.domain.UnitType;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class StrategiesTest {
    static final EtaFunction ETA = (a, b) -> a.distanceTo(b) / 8.0;   // 8 m/s
    final GeoPoint base = new GeoPoint(12.95, 77.60);

    Unit unit(String id, UnitType t, double north, double east) { return new Unit(id, t, "x", base.offset(north, east)); }

    @Test void noStrategyEverDoubleBooks() {
        Random r = new Random(7);
        for (AssignmentStrategy s : List.of(new NearestFreeStrategy(), new PriorityGreedyStrategy(), new HungarianBatchStrategy())) {
            for (int round = 0; round < 50; round++) {
                List<Unit> units = new ArrayList<>();
                for (int k = 0; k < 6; k++) units.add(unit("U" + k, UnitType.values()[k % 3], r.nextGaussian() * 3000, r.nextGaussian() * 3000));
                List<Need> needs = new ArrayList<>();
                for (int k = 0; k < 10; k++) needs.add(new Need(k, UnitType.values()[r.nextInt(3)], r.nextDouble() * 100, k,
                        base.offset(r.nextGaussian() * 3000, r.nextGaussian() * 3000)));
                Set<String> seen = new HashSet<>();
                for (Pick p : s.assign(needs, units, ETA)) {
                    assertTrue(seen.add(p.unitId()), s.name() + " double-booked " + p.unitId());
                    Unit u = units.stream().filter(x -> x.id.equals(p.unitId())).findFirst().orElseThrow();
                    Need n = needs.stream().filter(x -> x.incidentId() == p.incidentId()).findFirst().orElseThrow();
                    assertEquals(n.type(), u.type, "unit type matches need");
                }
            }
        }
    }

    @Test void scarceUnitGoesToHigherPriorityUnderPriorityStrategies() {
        List<Unit> one = List.of(unit("A", UnitType.AMBULANCE, 0, 0));
        Need low = new Need(1, UnitType.AMBULANCE, 10, 0, base.offset(500, 0));     // older, closer, low priority
        Need high = new Need(2, UnitType.AMBULANCE, 90, 1, base.offset(2000, 0));
        assertEquals(1, new NearestFreeStrategy().assign(List.of(low, high), one, ETA).get(0).incidentId(), "FIFO baseline");
        assertEquals(2, new PriorityGreedyStrategy().assign(List.of(low, high), one, ETA).get(0).incidentId());
        assertEquals(2, new HungarianBatchStrategy().assign(List.of(low, high), one, ETA).get(0).incidentId());
    }

    @Test void batchBeatsGreedyWhenGreedyStealsTheOnlyCloseUnit() {
        // Greedy gives the top incident its nearest unit (B), leaving the second incident with a far unit.
        // The batch solver sends A to the top incident (almost as close) and B to the second.
        GeoPoint i1 = base, i2 = base.offset(0, 2000);
        Unit a = new Unit("A", UnitType.AMBULANCE, "x", base.offset(0, -600));
        Unit b = new Unit("B", UnitType.AMBULANCE, "x", base.offset(0, 500));
        Need n1 = new Need(1, UnitType.AMBULANCE, 60, 0, i1), n2 = new Need(2, UnitType.AMBULANCE, 55, 0, i2);
        double greedy = total(new PriorityGreedyStrategy().assign(List.of(n1, n2), List.of(a, b), ETA));
        double batch = total(new HungarianBatchStrategy().assign(List.of(n1, n2), List.of(a, b), ETA));
        assertTrue(batch < greedy, "batch total ETA " + batch + " < greedy " + greedy);
    }

    static double total(List<Pick> picks) { return picks.stream().mapToDouble(Pick::etaS).sum(); }

    @Test void factoryKnowsAllStrategies() {
        assertEquals("nearest-free", AssignmentStrategy.byName("nearest").name());
        assertEquals("hungarian-batch", AssignmentStrategy.byName("hungarian-batch").name());
        assertThrows(IllegalArgumentException.class, () -> AssignmentStrategy.byName("magic"));
    }
}
