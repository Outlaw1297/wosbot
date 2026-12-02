package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;
import org.junit.jupiter.api.Test;

class ProfileRotationTest {

    @Test
    void aFinishedProfileWaitsWhileAnotherProfileStillHasDueWork() {
        ProfileRotation rotation = new ProfileRotation();
        rotation.finishedPass(50L);

        assertFalse(rotation.mayTakeSlot(50L, Set.of(40L)));
        assertTrue(rotation.mayTakeSlot(40L, Set.of(50L)));
    }

    @Test
    void theFinishedProfileRunsAgainAfterTheOtherProfileFinishes() {
        ProfileRotation rotation = new ProfileRotation();
        rotation.finishedPass(50L);
        rotation.finishedPass(40L);

        assertTrue(rotation.mayTakeSlot(50L, Set.of(40L)));
        assertTrue(rotation.mayTakeSlot(40L, Set.of()));
    }

    @Test
    void noOtherDueWorkLetsTheFinishedProfileContinue() {
        ProfileRotation rotation = new ProfileRotation();
        rotation.finishedPass(50L);

        assertTrue(rotation.mayTakeSlot(50L, Set.of()));
    }

    @Test
    void releasingASlotQuitsTheEmulatorUnlessTheSameEmulatorSwitchesCharacter() {
        assertTrue(TaskQueue.quitEmulatorOnSlotRelease(false));
        assertFalse(TaskQueue.quitEmulatorOnSlotRelease(true));
    }

    @Test
    void anUnfinishedProfileIsNotHeldBack() {
        ProfileRotation rotation = new ProfileRotation();

        assertTrue(rotation.mayTakeSlot(50L, Set.of(40L)));
        assertTrue(rotation.mayTakeSlot(40L, Set.of(50L)));
    }
}
