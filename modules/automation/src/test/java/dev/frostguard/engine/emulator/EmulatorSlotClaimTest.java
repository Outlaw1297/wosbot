package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EmulatorSlotClaimTest {

    @Test
    void aWaitingProfileKeepsAFreeSlotFromAnImmediateClaim() {
        assertFalse(EmulatorController.slotIsFreeForImmediateClaim(1, 0, 3));
        assertTrue(EmulatorController.slotIsFreeForImmediateClaim(0, 2, 3));
        assertFalse(EmulatorController.slotIsFreeForImmediateClaim(0, 3, 3));
    }
}
