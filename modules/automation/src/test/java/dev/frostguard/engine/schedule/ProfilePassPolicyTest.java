package dev.frostguard.engine.schedule;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfilePassPolicyTest {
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
}
