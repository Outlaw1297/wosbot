package dev.frostguard.engine.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfilePassPolicyTest {
    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 21, 12, 24, 1);

    @Test
    void finishedVisitYieldsTheSlotWhenAnotherProfileIsEnabled() {
        assertTrue(ProfilePassPolicy.yieldSlot(false, false, true));
    }

    @Test
    void dueWorkOrATaskThatJustRanKeepsTheCurrentVisit() {
        assertFalse(ProfilePassPolicy.yieldSlot(true, false, true));
        assertFalse(ProfilePassPolicy.yieldSlot(false, true, true));
    }

    @Test
    void singleProfileKeepsTheSlotUntilItsOwnIdleWindow() {
        assertFalse(ProfilePassPolicy.yieldSlot(false, false, false));
    }

    @Test
    void reuseWindowCoversTwoMinutesIncludingOverdueWork() {
        assertTrue(ProfilePassPolicy.dueWithinReuseWindow(NOW.minusMinutes(5), NOW));
        assertTrue(ProfilePassPolicy.dueWithinReuseWindow(NOW.plusSeconds(16), NOW));
        assertTrue(ProfilePassPolicy.dueWithinReuseWindow(NOW.plusMinutes(2), NOW));
        assertFalse(ProfilePassPolicy.dueWithinReuseWindow(NOW.plusMinutes(2).plusSeconds(1), NOW));
        assertFalse(ProfilePassPolicy.dueWithinReuseWindow(null, NOW));
    }

    @Test
    void keepsTheEmulatorForThisProfilesTaskDueSecondsLater() {
        assertTrue(ProfilePassPolicy.keepDeviceForOwnTask(NOW.plusSeconds(16), null, false, false, NOW));
    }

    @Test
    void closesTheEmulatorWhenTheNextOwnTaskIsBeyondTheWindow() {
        assertFalse(ProfilePassPolicy.keepDeviceForOwnTask(NOW.plusMinutes(5), null, false, false, NOW));
        assertFalse(ProfilePassPolicy.keepDeviceForOwnTask(null, null, false, false, NOW));
    }

    @Test
    void anOverdueOrEarlierSameEmulatorPeerTakesTheEmulatorInstead() {
        assertFalse(ProfilePassPolicy.keepDeviceForOwnTask(NOW.plusSeconds(30), null, true, false, NOW));
        assertFalse(ProfilePassPolicy.keepDeviceForOwnTask(
                NOW.plusSeconds(30), NOW.plusSeconds(10), false, false, NOW));
        assertTrue(ProfilePassPolicy.keepDeviceForOwnTask(
                NOW.plusSeconds(30), NOW.plusSeconds(30), false, false, NOW));
        assertTrue(ProfilePassPolicy.keepDeviceForOwnTask(
                NOW.plusSeconds(30), NOW.plusSeconds(90), false, false, NOW));
    }

    @Test
    void anotherEmulatorNeedingTheSlotStillGetsIt() {
        assertFalse(ProfilePassPolicy.keepDeviceForOwnTask(NOW.plusSeconds(16), null, false, true, NOW));
    }
}
