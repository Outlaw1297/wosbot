package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.PointData;
import org.junit.jupiter.api.Test;

class TrainingTroopTierBarTest {

    @Test
    void towardLowerBringsLowerCardsFromTheLeft() {
        assertTrue(TrainingTroopTierBar.towardLowerFrom().getX()
                < TrainingTroopTierBar.towardLowerTo().getX());
        assertEquals(773, TrainingTroopTierBar.towardLowerFrom().getY());
        assertEquals(773, TrainingTroopTierBar.towardLowerTo().getY());
    }

    @Test
    void probeStepIsAShortSlowDragTowardLowerTiers() {
        PointData from = TrainingTroopTierBar.probeStepTowardLowerFrom();
        PointData to = TrainingTroopTierBar.probeStepTowardLowerTo();
        int stepPx = to.getX() - from.getX();
        int resetPx = TrainingTroopTierBar.towardLowerTo().getX() - TrainingTroopTierBar.towardLowerFrom().getX();

        assertEquals(773, from.getY());
        assertEquals(773, to.getY());
        assertTrue(stepPx > 0, "Finger left→right brings lower cards in from the left");
        assertTrue(stepPx <= 130, "A probe step must stay under one ~135 px card, was " + stepPx);
        assertTrue(stepPx * 4 <= resetPx, "A probe step must be a fraction of the reset travel");
        assertTrue(stepPx * 1000 / TrainingTroopTierBar.PROBE_STEP_DURATION_MS <= 200,
                "A probe step must be slow enough not to fling the bar");
        assertTrue(TrainingTroopTierBar.PROBE_STEPS_PER_TIER * stepPx > 137,
                "Steps allowed per tier must cover one card");
    }

    @Test
    void towardHigherIsTheOppositeOfTowardLower() {
        assertEquals(TrainingTroopTierBar.towardLowerTo(), TrainingTroopTierBar.towardHigherFrom());
        assertEquals(TrainingTroopTierBar.towardLowerFrom(), TrainingTroopTierBar.towardHigherTo());
    }
}
