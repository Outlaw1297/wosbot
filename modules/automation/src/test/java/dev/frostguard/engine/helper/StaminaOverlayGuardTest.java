package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class StaminaOverlayGuardTest {

    @Test
    void detectsFullScreenOverlaysThatHideHudStamina() {
        assertTrue(StaminaHelper.isBlockingHudOverlay("Myriad Bazaar"));
        assertTrue(StaminaHelper.isBlockingHudOverlay("Top-up Center"));
        assertTrue(StaminaHelper.isBlockingHudOverlay("Events"));
        assertTrue(StaminaHelper.isBlockingHudOverlay("Chief Order"));
    }

    @Test
    void allowsNormalHomeOrBlankHeaders() {
        assertFalse(StaminaHelper.isBlockingHudOverlay(""));
        assertFalse(StaminaHelper.isBlockingHudOverlay(null));
        assertFalse(StaminaHelper.isBlockingHudOverlay("Obtain more"));
        assertFalse(StaminaHelper.isBlockingHudOverlay("Stamina"));
    }
}
