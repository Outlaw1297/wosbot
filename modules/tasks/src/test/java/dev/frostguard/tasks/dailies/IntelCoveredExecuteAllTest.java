package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.tasks.dailies.IntelligenceRoutine.ExecuteAllState;

class IntelCoveredExecuteAllTest {

    /** Live reads from 2026-12-24 while another screen covered the button. */
    @Test
    void aCoveredButtonIsNotReadAsFinished() {
        assertEquals(ExecuteAllState.UNKNOWN, IntelligenceRoutine.classifyExecuteAllFill(113, 406));
        assertEquals(ExecuteAllState.UNKNOWN, IntelligenceRoutine.classifyExecuteAllFill(102, 278));
    }

    @Test
    void aButtonStillBlueWaitsAnHourInsteadOfAMinute() {
        IntelligenceRoutine routine = routine(9301L);
        LocalDateTime now = LocalDateTime.now();

        assertFalse(routine.settleCoveredExecuteAll(ExecuteAllState.ACTIVE, "snapshot=test", now));

        assertScheduled(routine, now.plusMinutes(60));
        assertNull(routine.getStaminaDeferral(), "the stamina cost was never read, so this is only a fallback");
    }

    @Test
    void aButtonStillUnreadableWaitsTenMinutes() {
        IntelligenceRoutine routine = routine(9302L);
        LocalDateTime now = LocalDateTime.now();

        assertFalse(routine.settleCoveredExecuteAll(ExecuteAllState.UNKNOWN, "snapshot=test", now));

        assertScheduled(routine, now.plusMinutes(10));
    }

    @Test
    void aGreyButtonContinuesTheVisitWithoutRescheduling() {
        IntelligenceRoutine routine = routine(9303L);
        LocalDateTime originalSchedule = routine.getScheduled();

        assertTrue(routine.settleCoveredExecuteAll(
                ExecuteAllState.EXHAUSTED, "snapshot=test", LocalDateTime.now()));

        assertEquals(originalSchedule, routine.getScheduled());
    }

    private static void assertScheduled(IntelligenceRoutine routine, LocalDateTime expected) {
        assertTrue(Duration.between(expected, routine.getScheduled()).abs().compareTo(Duration.ofSeconds(5)) < 0,
                () -> "expected " + expected + " but was " + routine.getScheduled());
    }

    private static IntelligenceRoutine routine(long profileId) {
        AccountDescriptor profile = new AccountDescriptor(profileId, "Test", "0", true, 1L, 30L);
        return new IntelligenceRoutine(profile, TpDailyTaskEnum.INTEL);
    }
}
