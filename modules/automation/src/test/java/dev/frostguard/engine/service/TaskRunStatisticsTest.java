package dev.frostguard.engine.service;

import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskRunStatisticsTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 19, 8, 40);

    private static TaskRunRecordData run(long profileId, String profile, String task, LocalDateTime finishedAt,
                                         int seconds, TaskRunOutcome outcome, int warnings, String detail) {
        return new TaskRunRecordData(profileId, profile, task, finishedAt.minusSeconds(seconds), finishedAt,
                outcome, warnings, detail, finishedAt.plusHours(1));
    }

    @Test
    void completedRunWithWarningsCountsAsWarnedNotClean() {
        List<TaskRunRecordData> runs = List.of(
                run(1, "Farm 1", "Life Essence", NOW.minusMinutes(30), 27, TaskRunOutcome.COMPLETED, 1,
                        "Life Essence Shop sub-tab was not confirmed"),
                run(1, "Farm 1", "Storehouse Chest", NOW.minusMinutes(20), 13, TaskRunOutcome.COMPLETED, 0, null));

        TaskRunStatistics.Summary summary = TaskRunStatistics.summarize(runs, TaskRunStatistics.Window.DAY, NOW);

        assertEquals(2, summary.totals().runs());
        assertEquals(1, summary.totals().clean());
        assertEquals(1, summary.totals().warned());
        assertEquals(1, summary.issues().size());
        assertEquals(TaskRunStatistics.Category.WARNED, summary.issues().get(0).category());
        assertEquals("Life Essence", summary.issues().get(0).taskName());
    }

    @Test
    void dayWindowUsesHourlyBucketsEndingInTheCurrentHour() {
        List<TaskRunRecordData> runs = List.of(
                run(1, "Farm 1", "Intel", LocalDateTime.of(2026, 12, 18, 9, 0), 60, TaskRunOutcome.FAILED, 0,
                        "IllegalStateException: march queue unreadable"),
                run(1, "Farm 1", "Intel", LocalDateTime.of(2026, 12, 19, 8, 5), 30, TaskRunOutcome.COMPLETED, 0, null),
                run(1, "Farm 1", "Intel", LocalDateTime.of(2026, 12, 18, 8, 59), 30, TaskRunOutcome.COMPLETED, 0, null));

        TaskRunStatistics.Summary summary = TaskRunStatistics.summarize(runs, TaskRunStatistics.Window.DAY, NOW);

        assertEquals(LocalDateTime.of(2026, 12, 18, 9, 0), summary.from());
        assertEquals(24, summary.timeline().size());
        assertEquals(1, summary.timeline().get(0).tally().failed());
        assertEquals(LocalDateTime.of(2026, 12, 19, 8, 0), summary.timeline().get(23).start());
        assertEquals(1, summary.timeline().get(23).tally().clean());
        assertEquals(2, summary.totals().runs(), "a run before the window start is excluded");
    }

    @Test
    void threeDayAndWeekWindowsAlignToSixHourAndDayBoundaries() {
        assertEquals(LocalDateTime.of(2026, 12, 16, 12, 0), TaskRunStatistics.Window.THREE_DAYS.startFor(NOW));
        assertEquals(LocalDateTime.of(2026, 12, 13, 0, 0), TaskRunStatistics.Window.WEEK.startFor(NOW));
        assertEquals(TaskRunStatistics.Window.WEEK, TaskRunStatistics.Window.fromKey("7D").orElseThrow());
        assertEquals(TaskRunStatistics.Window.DAY, TaskRunStatistics.Window.fromKey(null).orElseThrow());
        assertTrue(TaskRunStatistics.Window.fromKey("30d").isEmpty());
    }

    @Test
    void tasksAndAccountsCarryDurationsAndOutcomeMix() {
        List<TaskRunRecordData> runs = List.of(
                run(1, "Farm 1", "Gather", NOW.minusHours(3), 40, TaskRunOutcome.COMPLETED, 0, null),
                run(1, "Farm 1", "Gather", NOW.minusHours(2), 80, TaskRunOutcome.PREEMPTED, 0, "Bear Trap"),
                run(2, "Farm 2", "Gather", NOW.minusHours(1), 60, TaskRunOutcome.COOLDOWN, 0,
                        "ProfileCooldownException: operator intervention required"),
                run(2, "Farm 2", "Bank", NOW.minusMinutes(10), 20, TaskRunOutcome.COMPLETED, 0, null));

        TaskRunStatistics.Summary summary = TaskRunStatistics.summarize(runs, TaskRunStatistics.Window.DAY, NOW);

        TaskRunStatistics.TaskRow gather = summary.tasks().get(0);
        assertEquals("Gather", gather.taskName());
        assertEquals(3, gather.tally().runs());
        assertEquals(1, gather.tally().preempted());
        assertEquals(1, gather.tally().cooldown());
        assertEquals(60, gather.tally().averageSeconds());
        assertEquals(80, gather.tally().maxSeconds());
        assertEquals(NOW.minusHours(1), gather.tally().lastFinishedAt());

        assertEquals(List.of("Farm 1", "Farm 2"),
                summary.accounts().stream().map(TaskRunStatistics.AccountRow::accountName).toList());
        assertEquals(120, summary.accounts().get(0).tally().busySeconds());
        assertEquals(200, summary.totals().busySeconds());
    }

    @Test
    void issuesGroupMessagesThatDifferOnlyInNumbersAndKeepTheLatestWording() {
        List<TaskRunRecordData> runs = new ArrayList<>();
        runs.add(run(1, "Farm 1", "Intel", NOW.minusHours(5), 10, TaskRunOutcome.FAILED, 0,
                "Timer 00:12:31 could not be read"));
        runs.add(run(1, "Farm 1", "Intel", NOW.minusHours(1), 10, TaskRunOutcome.FAILED, 0,
                "Timer 01:02:03 could not be read"));
        runs.add(run(1, "Farm 1", "Intel", NOW.minusHours(2), 10, TaskRunOutcome.COMPLETED, 2,
                "Timer 00:40:00 could not be read"));
        runs.add(run(1, "Farm 1", "Bank", NOW.minusHours(3), 10, TaskRunOutcome.FAILED, 0, null));

        TaskRunStatistics.Summary summary = TaskRunStatistics.summarize(runs, TaskRunStatistics.Window.DAY, NOW);

        TaskRunStatistics.Issue top = summary.issues().get(0);
        assertEquals(2, top.count());
        assertEquals(TaskRunStatistics.Category.FAILED, top.category());
        assertEquals("Timer 01:02:03 could not be read", top.detail());
        assertEquals(NOW.minusHours(1), top.lastSeenAt());
        assertEquals(3, summary.issues().size(), "warnings and failures of the same text stay separate");
    }

    @Test
    void emptyHistoryProducesZeroedTimeline() {
        TaskRunStatistics.Summary summary = TaskRunStatistics.summarize(List.of(), TaskRunStatistics.Window.WEEK, NOW);

        assertEquals(7, summary.timeline().size());
        assertEquals(0, summary.totals().runs());
        assertEquals(0, summary.totals().averageSeconds());
        assertTrue(summary.tasks().isEmpty());
        assertTrue(summary.issues().isEmpty());
    }
}
