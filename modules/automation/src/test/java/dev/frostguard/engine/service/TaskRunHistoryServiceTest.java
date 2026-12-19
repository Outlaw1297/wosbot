package dev.frostguard.engine.service;

import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskRunHistoryServiceTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 18, 19, 40);

    @Test
    void completedRunWithWarningsIsFlaggedAndNeverShownAsClean() {
        TaskRunRecordData unknownOutcome = new TaskRunRecordData(3L, "Farm", "Life Essence",
                NOW.minusMinutes(6).minusSeconds(27), NOW.minusMinutes(6), TaskRunOutcome.COMPLETED, 1,
                "Life Essence Shop sub-tab was not confirmed; weekly scroll availability is unknown.",
                NOW.plusMinutes(10));

        String text = TaskRunHistoryService.formatRecent(List.of(unknownOutcome), NOW, 3500);

        assertTrue(text.contains("19:34 ⚠️ Farm · Life Essence · 27s"), text);
        assertTrue(text.contains("1 warning: Life Essence Shop sub-tab was not confirmed"), text);
        assertTrue(text.contains("→ next 19:50"), text);
        assertFalse(text.contains("✅"), text);
    }

    @Test
    void failureShowsReasonAndRemovedTaskHasNoNextRun() {
        TaskRunRecordData failed = new TaskRunRecordData(2L, "Farm", "Intel",
                NOW.minusMinutes(3), NOW.minusMinutes(1), TaskRunOutcome.FAILED, 0,
                "IllegalStateException: march queue unreadable", NOW.plusMinutes(4));
        TaskRunRecordData removed = new TaskRunRecordData(2L, "Farm", "Gift Codes",
                NOW.minusMinutes(5), NOW.minusMinutes(4), TaskRunOutcome.COMPLETED, 0, null, null);

        String text = TaskRunHistoryService.formatRecent(List.of(failed, removed), NOW, 3500);

        assertTrue(text.contains("19:39 ❌ Farm · Intel · 2m 0s\n    failed: IllegalStateException: march queue unreadable"), text);
        assertTrue(text.contains("19:36 ✅ Farm · Gift Codes · 1m 0s"), text);
        assertTrue(text.contains("→ removed from queue"), text);
    }

    @Test
    void runsFromAnotherDayShowTheWeekday() {
        TaskRunRecordData yesterday = new TaskRunRecordData(2L, "Farm", "Bank",
                NOW.minusDays(1).minusSeconds(10), NOW.minusDays(1), TaskRunOutcome.COOLDOWN, 0,
                "ProfileCooldownException: operator intervention required", NOW.plusHours(20));

        String text = TaskRunHistoryService.formatRecent(List.of(yesterday), NOW, 3500);

        assertTrue(text.contains("Thu 19:40 🧊 Farm · Bank"), text);
        assertTrue(text.contains("profile cooldown: ProfileCooldownException"), text);
        assertTrue(text.contains("→ next Sat 15:40"), text);
    }

    @Test
    void longHistoryIsCutAtWholeRunsAndCountsWhatWasLeftOut() {
        List<TaskRunRecordData> runs = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            runs.add(new TaskRunRecordData(2L, "Farm", "Task " + i, NOW.minusMinutes(i + 1),
                    NOW.minusMinutes(i), TaskRunOutcome.COMPLETED, 0, null, NOW.plusHours(1)));
        }

        String text = TaskRunHistoryService.formatRecent(runs, NOW, 600);

        assertTrue(text.length() <= 600, () -> "length " + text.length());
        assertTrue(text.contains("Task 0 "), text);
        assertTrue(text.matches("(?s).*… \\d+ older runs not shown$"), text);
    }

    @Test
    void emptyHistorySaysSo() {
        assertTrue(TaskRunHistoryService.formatRecent(List.of(), NOW, 3500)
                .contains("No task runs recorded in the last 7 days."));
    }

    @Test
    void limitDefaultsAndIsCapped() {
        assertEquals(TaskRunHistoryService.DEFAULT_RECENT_LIMIT, TaskRunHistoryService.clampLimit(0));
        assertEquals(40, TaskRunHistoryService.clampLimit(40));
        assertEquals(TaskRunHistoryService.MAX_RECENT_LIMIT, TaskRunHistoryService.clampLimit(10_000));
    }
}
