package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class IntelMarchSaturationTest {

    @Test
    void detectsFullWildernessMarchHeader() {
        assertTrue(IntelligenceRoutine.isSaturatedMarchHeader("Marching 6/6"));
        assertTrue(IntelligenceRoutine.isSaturatedMarchHeader("6/6"));
        assertTrue(IntelligenceRoutine.isSaturatedMarchHeader("Marching 4 / 4 Gathering"));
    }

    @Test
    void rejectsPartialOrMissingCounts() {
        assertFalse(IntelligenceRoutine.isSaturatedMarchHeader("Marching 3/6"));
        assertFalse(IntelligenceRoutine.isSaturatedMarchHeader("Gathering Meat"));
        assertFalse(IntelligenceRoutine.isSaturatedMarchHeader(""));
        assertFalse(IntelligenceRoutine.isSaturatedMarchHeader(null));
    }
}
