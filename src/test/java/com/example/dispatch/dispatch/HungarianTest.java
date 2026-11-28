package com.example.dispatch.dispatch;

import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Random;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** The hand-written Hungarian solver must match brute force on every small instance. */
class HungarianTest {
    static final Random RNG = new Random(1234);

    @RepeatedTest(300)
    void matchesBruteForce() {
        int n = 1 + RNG.nextInt(6), m = n + RNG.nextInt(3);
        double[][] c = new double[n][m];
        for (double[] row : c) for (int j = 0; j < m; j++) row[j] = RNG.nextInt(4) == 0 ? RNG.nextInt(3) : RNG.nextDouble() * 100;
        int[] a = Hungarian.solve(c);
        Set<Integer> used = new HashSet<>();
        for (int j : a) assertTrue(used.add(j), "columns are distinct");
        assertEquals(brute(c, 0, new boolean[m]), Hungarian.total(c, a), 1e-9);
    }

    static double brute(double[][] c, int row, boolean[] used) {
        if (row == c.length) return 0;
        double best = Double.MAX_VALUE;
        for (int j = 0; j < c[0].length; j++) {
            if (used[j]) continue;
            used[j] = true;
            best = Math.min(best, c[row][j] + brute(c, row + 1, used));
            used[j] = false;
        }
        return best;
    }

    @Test void rejectsMoreRowsThanColumns() {
        assertThrows(IllegalArgumentException.class, () -> Hungarian.solve(new double[3][2]));
    }
}
