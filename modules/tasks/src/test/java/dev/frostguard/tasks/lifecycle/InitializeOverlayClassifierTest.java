package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class InitializeOverlayClassifierTest {

    @Test
    void detectsJourneyOfLightLaunchPromoFromTitleAndSetForth() {
        assertTrue(InitializeRoutine.isJourneyOfLightLaunchPromoText(
                "Journey of Light", "Send an expedition Set Forth"));
        assertFalse(InitializeRoutine.isJourneyOfLightLaunchPromoText(
                "Journey of Light", "Claim watches"));
        assertFalse(InitializeRoutine.isJourneyOfLightLaunchPromoText(
                "Events", "Set Forth"));
    }

    @Test
    void detectsArenaOfExpeditionHeader() {
        assertTrue(InitializeRoutine.isArenaExpeditionHeaderText("Arena of Expedition"));
        assertFalse(InitializeRoutine.isArenaExpeditionHeaderText("Exploration"));
        assertFalse(InitializeRoutine.isArenaExpeditionHeaderText("Arena"));
        assertFalse(InitializeRoutine.isArenaExpeditionHeaderText(null));
    }

    @Test
    void detectsDefensiveFormationHeader() {
        assertTrue(InitializeRoutine.isDefensiveFormationHeaderText("Defensive Formation Setup"));
        assertFalse(InitializeRoutine.isDefensiveFormationHeaderText("Arena of Expedition"));
        assertFalse(InitializeRoutine.isDefensiveFormationHeaderText(null));
    }
}
