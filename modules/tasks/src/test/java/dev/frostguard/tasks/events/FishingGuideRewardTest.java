package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FishingGuideRewardTest {

    @Test
    void recognizesTheNewGuideCardAndAMisreadContinueLine() {
        assertTrue(FishingGuideReward.present(
                "Congratulations on earning a new Guide!",
                "Tap anywhere to continue"));
        assertTrue(FishingGuideReward.present(
                "Congratulatons on earning a new Gulde",
                "Tap anywhere to contlnue"));
        assertTrue(FishingGuideReward.present(
                "Congratulations on earning a new Guide!",
                ""));
    }

    @Test
    void ignoresTheHaulScreenAndAContinueLineWithoutTheGuideHeading() {
        assertFalse(FishingGuideReward.present("Haul", "Exit"));
        assertFalse(FishingGuideReward.present("Congratulations", "Tap anywhere to continue"));
        assertFalse(FishingGuideReward.present(null, null));
    }
}
