package com.example.dispatch.geo;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class CorrectionRerankTest {
    @Test
    void learnedCorrectionsImproveRepeatedPhrasingsAndNeverHurtNewOnes() {
        CorrectionRerankEval.Result r = CorrectionRerankEval.run(1);
        assertTrue(r.logged() > 0);
        assertTrue(r.repeatAfter() > r.repeatBefore(), r.toString());
        assertTrue(r.newAfter() >= r.newBefore(), r.toString());
    }
}
