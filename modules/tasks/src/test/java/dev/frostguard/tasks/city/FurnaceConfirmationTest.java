package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.ImageSearchResultData;
import org.junit.jupiter.api.Test;

class FurnaceConfirmationTest {

    @Test
    void theMeasuredBlueUpgradeIsAcceptedAndFinishIsNot() {
        assertTrue(PrioritiseFurnaceRoutine.acceptsFurnaceConfirmation(
                ImageSearchResultData.hit(538, 1196, 79.838)));
        assertFalse(PrioritiseFurnaceRoutine.acceptsFurnaceConfirmation(
                ImageSearchResultData.hit(538, 1196, 74)));
        assertFalse(PrioritiseFurnaceRoutine.acceptsFurnaceConfirmation(
                ImageSearchResultData.hit(200, 1196, 90)));
        assertFalse(PrioritiseFurnaceRoutine.acceptsFurnaceConfirmation(
                ImageSearchResultData.miss()));
    }

    @Test
    void aDayClockOnTheBlueButtonIsARealTimer() {
        assertEquals(7 * 24 * 60 + 5 * 60, PrioritiseFurnaceRoutine.minutesFromUpgradeText("7d 05:00:04"));
    }

    @Test
    void theUpgradeWordAloneIsNotATimer() {
        assertNull(PrioritiseFurnaceRoutine.minutesFromUpgradeText("Upgrade"));
    }
}
