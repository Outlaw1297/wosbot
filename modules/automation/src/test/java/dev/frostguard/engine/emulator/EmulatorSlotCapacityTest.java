package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class EmulatorSlotCapacityTest {

    @Test
    void occupiedCapacityCountsUnownedHandoffReservations() {
        assertEquals(5, EmulatorController.occupiedCapacity(4, 1));
        assertEquals(5, EmulatorController.occupiedCapacity(5, 0));
    }

    @Test
    void handoffClaimSkipsWaitingQueueGate() {
        // Donor often re-queues before the peer wakes; handoff must still claim.
        assertFalse(EmulatorController.slotIsFreeForImmediateClaim(1, 5, 5, false));
        assertTrue(EmulatorController.slotIsFreeForImmediateClaim(1, 5, 5, true));
        assertTrue(EmulatorController.slotIsFreeForImmediateClaim(0, 5, 5, true));
    }

    @Test
    void handoffReservationExpiresAfterTtl() {
        assertFalse(EmulatorController.handoffReservationExpired(1_000L, 1_000L + 119_999L, 120_000L));
        assertTrue(EmulatorController.handoffReservationExpired(1_000L, 1_000L + 120_000L, 120_000L));
    }

    @Test
    void sameEmulatorHandoffYieldsWhenOtherEmulatorsAreWaiting() {
        assertTrue(EmulatorSlotFairness.allowSameEmulatorHandoff(true, false));
        assertFalse(EmulatorSlotFairness.allowSameEmulatorHandoff(true, true));
        assertFalse(EmulatorSlotFairness.allowSameEmulatorHandoff(false, false));
        assertFalse(EmulatorSlotFairness.allowSameEmulatorHandoff(false, true));
    }

    @Test
    void otherEmulatorDemandIncludesDueWorkBeforeQueueJoin() {
        assertFalse(EmulatorSlotFairness.otherEmulatorDemand(false, false));
        assertTrue(EmulatorSlotFairness.otherEmulatorDemand(true, false));
        assertTrue(EmulatorSlotFairness.otherEmulatorDemand(false, true));
        assertTrue(EmulatorSlotFairness.otherEmulatorDemand(true, true));
        // Due work alone must suppress same-emulator handoff.
        assertFalse(EmulatorSlotFairness.allowSameEmulatorHandoff(
                true, EmulatorSlotFairness.otherEmulatorDemand(false, true)));
    }
}
