package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.PointData;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The lower-tier reset (finger left→right) works live. The higher-tier return
 * must mirror that travel with the same duration; a default-duration long swipe
 * left the bar on T5 after a confirmed T9/T10 max.
 */
class TrainingTroopTierBarSwipeTest {

    @Test
    void higherTierResetMirrorsLowerTierTravel() {
        PointData lowerFrom = TrainingTroopTierBar.towardLowerFrom();
        PointData lowerTo = TrainingTroopTierBar.towardLowerTo();
        PointData higherFrom = TrainingTroopTierBar.towardHigherFrom();
        PointData higherTo = TrainingTroopTierBar.towardHigherTo();

        assertEquals(lowerFrom, higherTo);
        assertEquals(lowerTo, higherFrom);
        assertTrue(higherFrom.getX() > higherTo.getX(),
                "Higher-tier reset must drag right→left so high cards enter the viewport");
        assertEquals(TrainingTroopTierBar.RESET_DURATION_MS, 800);
        assertEquals(TrainingTroopTierBar.RESET_SWIPES, 2);
    }
}
