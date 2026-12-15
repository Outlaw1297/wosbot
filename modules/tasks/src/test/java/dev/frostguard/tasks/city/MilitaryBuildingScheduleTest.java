package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class MilitaryBuildingScheduleTest {

    @Test
    void idleUsesConfiguredHoursAndDoesNotUseInterval() {
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decide(
                MilitaryBuildingSchedule.VisitOutcome.IDLE, 60, 8, 5);

        assertEquals(MilitaryBuildingSchedule.VisitOutcome.IDLE, decision.outcome());
        assertEquals(Duration.ofHours(8), decision.delay());
        assertEquals(
                LocalDateTime.of(2026, 12, 8, 10, 0).plusHours(8),
                MilitaryBuildingSchedule.nextRun(decision, LocalDateTime.of(2026, 12, 8, 10, 0)));
    }

    @Test
    void actionUsesConfiguredIntervalMinutes() {
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decide(
                MilitaryBuildingSchedule.VisitOutcome.ACTION_DISPATCHED, 45, 8, 5);

        assertEquals(MilitaryBuildingSchedule.VisitOutcome.ACTION_DISPATCHED, decision.outcome());
        assertEquals(Duration.ofMinutes(45), decision.delay());
    }

    @Test
    void unknownUsesRetryMinutesWithoutRecordingSuccessSemantics() {
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decide(
                MilitaryBuildingSchedule.VisitOutcome.UNKNOWN, 60, 8, 5);

        assertEquals(MilitaryBuildingSchedule.VisitOutcome.UNKNOWN, decision.outcome());
        assertEquals(Duration.ofMinutes(5), decision.delay());
        assertTrue(decision.reason().toLowerCase().contains("unknown"));
    }

    @Test
    void busyUsesCountdownPlusMarginAndDoesNotUseUnknownRetry() {
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decideBusy(
                Duration.ofHours(1).plusMinutes(21).plusSeconds(45), 60);

        assertEquals(MilitaryBuildingSchedule.VisitOutcome.BUSY, decision.outcome());
        assertEquals(Duration.ofHours(1).plusMinutes(22).plusSeconds(45), decision.delay());
        assertTrue(decision.reason().toLowerCase().contains("healing in progress"));
        assertFalse(decision.reason().toLowerCase().contains("unknown"));
    }

    @Test
    void busyFallsBackToIntervalWhenCountdownUnread() {
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decideBusy(null, 60);

        assertEquals(MilitaryBuildingSchedule.VisitOutcome.BUSY, decision.outcome());
        assertEquals(Duration.ofMinutes(60), decision.delay());
    }

    @Test
    void ocrHelpersMatchCustomTaskBranches() {
        assertTrue(MilitaryBuildingSchedule.startsWithZero("0 / 120"));
        assertTrue(MilitaryBuildingSchedule.startsWithZero("012"));
        assertFalse(MilitaryBuildingSchedule.startsWithZero("10 / 120"));
        assertFalse(MilitaryBuildingSchedule.startsWithZero(""));

        assertTrue(MilitaryBuildingSchedule.startsWithParenZero("(0)"));
        assertTrue(MilitaryBuildingSchedule.startsWithParenZero("(0) Free"));
        assertFalse(MilitaryBuildingSchedule.startsWithParenZero("(1)"));
        assertFalse(MilitaryBuildingSchedule.startsWithParenZero("0"));

        assertTrue(MilitaryBuildingSchedule.containsIgnoreCase("Tap Heal", "heal"));
        assertTrue(MilitaryBuildingSchedule.containsIgnoreCase("ENLIST Now", "enlist"));
        assertFalse(MilitaryBuildingSchedule.containsIgnoreCase("Claim", "heal"));
    }
}
