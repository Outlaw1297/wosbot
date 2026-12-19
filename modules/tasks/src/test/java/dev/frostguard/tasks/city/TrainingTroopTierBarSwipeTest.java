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

    @Test
    void pageStepKeepsCardsInCommonWithThePreviousPage() {
        PointData from = TrainingTroopTierBar.pageTowardLowerFrom();
        PointData to = TrainingTroopTierBar.pageTowardLowerTo();

        assertTrue(to.getX() > from.getX(), "Lower tiers enter from the left, so the finger travels left→right");
        int travel = to.getX() - from.getX();
        // Five cards are visible; a one-pitch step leaves four cards to confirm continuity.
        assertTrue(travel <= TrainingTierBarReader.CARD_PITCH_PX,
                "Page step must move the bar by at most one card: " + travel + "px");
        double pxPerMs = (double) travel / TrainingTroopTierBar.PAGE_STEP_DURATION_MS;
        assertTrue(pxPerMs <= 0.2,
                "Page step must be a gentle drag so the bar does not fling: " + pxPerMs + " px/ms");
    }

    @Test
    void pageStepsCanCrossTheWholeBarWithinThePageLimit() {
        int travel = TrainingTroopTierBar.pageTowardLowerTo().getX() - TrainingTroopTierBar.pageTowardLowerFrom().getX();
        // From T8-T12 to T1-T5 the bar moves seven pitches.
        int stepsNeeded = (int) Math.ceil(7.0 * TrainingTierBarReader.CARD_PITCH_PX / travel);
        assertTrue(stepsNeeded + 1 <= TrainingTierSelector.MAX_PAGES,
                stepsNeeded + " steps need more pages than " + TrainingTierSelector.MAX_PAGES);
    }
}
