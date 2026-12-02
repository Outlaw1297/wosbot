package dev.frostguard.engine.schedule;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProfileTurnPolicyTest {

    @Test
    void turnEndsAfterTheIdleLimitWhenAnotherProfileCanRun() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 11, 0);
        assertTrue(ProfileTurnPolicy.endTurn(true, now.minusMinutes(10), now, 10));
        assertFalse(ProfileTurnPolicy.endTurn(true, now.minusMinutes(9), now, 10));
        assertFalse(ProfileTurnPolicy.endTurn(false, now.minusHours(2), now, 10));
    }

    @Test
    void idleProfileRejoinsTheQueueAfterTheSameLimit() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 11, 0);
        assertTrue(ProfileTurnPolicy.requeueIdleProfile(true, false, now.minusMinutes(10), now, 10));
        assertFalse(ProfileTurnPolicy.requeueIdleProfile(true, true, now.minusMinutes(30), now, 10));
        assertFalse(ProfileTurnPolicy.requeueIdleProfile(true, false, now.minusMinutes(4), now, 10));
        assertFalse(ProfileTurnPolicy.requeueIdleProfile(false, false, now.minusHours(3), now, 10));
    }

    @Test
    void dueTaskStaysDueAndShortCooldownWaitsForTheNextTurn() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 30, 11, 0);
        LocalDateTime overdue = now.minusHours(9);
        LocalDateTime soon = now.plusMinutes(1);
        LocalDateTime later = now.plusHours(4);

        assertEquals(overdue, ProfileTurnPolicy.rescheduleSkippedTask(overdue, now, 10));
        assertEquals(now.plusMinutes(10), ProfileTurnPolicy.rescheduleSkippedTask(soon, now, 10));
        assertEquals(later, ProfileTurnPolicy.rescheduleSkippedTask(later, now, 10));
        assertEquals(now.plusMinutes(10), ProfileTurnPolicy.rescheduleSkippedTask(null, now, 10));
    }
}
