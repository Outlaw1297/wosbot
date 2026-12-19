package dev.frostguard.engine.schedule;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.TaskRunHistoryService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskQueueRunHistoryTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void completedRunThatLoggedAWarningKeepsTheWarningAndTheChosenNextRun() {
        AccountDescriptor profile = persistedProfile();
        LocalDateTime nextRun = LocalDateTime.now().plusMinutes(10).truncatedTo(ChronoUnit.SECONDS);
        ScriptedTask task = new ScriptedTask(profile, () -> {}, nextRun,
                "Weekly scroll availability is unknown.");
        LocalDateTime before = LocalDateTime.now();

        assertTrue(new TaskQueue(profile).executeTask(task));

        TaskRunRecordData run = onlyRun(profile);
        assertEquals(TaskRunOutcome.COMPLETED, run.outcome());
        assertEquals(1, run.warningCount());
        assertEquals("Weekly scroll availability is unknown.", run.detail());
        assertEquals(nextRun, run.nextRunAt());
        assertEquals(profile.getName(), run.profileName());
        assertEquals(TpDailyTaskEnum.INITIALIZE.getName(), run.taskName());
        assertFalse(run.startedAt().isBefore(before.truncatedTo(ChronoUnit.MILLIS)));
        assertFalse(run.finishedAt().isBefore(run.startedAt()));
    }

    @Test
    void warningsFromAnEarlierRunAreNotCarriedIntoTheNextRecord() {
        AccountDescriptor profile = persistedProfile();
        LocalDateTime nextRun = LocalDateTime.now().plusMinutes(10).truncatedTo(ChronoUnit.SECONDS);
        ScriptedTask task = new ScriptedTask(profile, () -> {}, nextRun, "first run warning");
        TaskQueue queue = new TaskQueue(profile);
        assertTrue(queue.executeTask(task));

        task.warning = null;
        assertTrue(queue.executeTask(task));

        TaskRunRecordData latest = TaskRunHistoryService.obtain().recent(profile.getId(), 5).getFirst();
        assertEquals(TaskRunOutcome.COMPLETED, latest.outcome());
        assertEquals(0, latest.warningCount());
        assertNull(latest.detail());
    }

    @Test
    void unexpectedFailureRecordsTheReasonAndTheQueueRetryTime() {
        AccountDescriptor profile = persistedProfile();
        ScriptedTask task = new ScriptedTask(profile, () -> {
            throw new IllegalStateException("march queue unreadable");
        }, null, null);
        LocalDateTime before = LocalDateTime.now();

        assertFalse(new TaskQueue(profile).executeTask(task));

        TaskRunRecordData run = onlyRun(profile);
        assertEquals(TaskRunOutcome.FAILED, run.outcome());
        assertEquals("IllegalStateException: march queue unreadable", run.detail());
        assertCloseTo(task.getScheduled(), run.nextRunAt());
        assertCloseTo(before.plusMinutes(5), run.nextRunAt());
    }

    @Test
    void profileCooldownIsRecordedAsCooldownNotAsCompleted() {
        AccountDescriptor profile = persistedProfile();
        LocalDateTime retryAt = LocalDateTime.now().plusHours(1).truncatedTo(ChronoUnit.SECONDS);
        ScriptedTask task = new ScriptedTask(profile, () -> {
            throw new ProfileCooldownException("operator intervention required", retryAt,
                    new ActionRequiredContext(
                            "test.operator-intervention",
                            "Operator intervention required",
                            "Task can continue",
                            "Operator-owned blocker",
                            "Bounded recovery exhausted",
                            "Pause and retry"));
        }, null, null);

        assertFalse(new CooldownQueue(profile).executeTask(task));

        TaskRunRecordData run = onlyRun(profile);
        assertEquals(TaskRunOutcome.COOLDOWN, run.outcome());
        assertTrue(run.detail().contains("operator intervention required"), run.detail());
        assertCloseTo(retryAt, run.nextRunAt());
    }

    private static TaskRunRecordData onlyRun(AccountDescriptor profile) {
        List<TaskRunRecordData> runs = TaskRunHistoryService.obtain().recent(profile.getId(), 5);
        assertEquals(1, runs.size(), () -> "runs: " + runs);
        return runs.getFirst();
    }

    private static AccountDescriptor persistedProfile() {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Run history " + UUID.randomUUID(), "0", false, 100L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        return profile;
    }

    private static void assertCloseTo(LocalDateTime expected, LocalDateTime actual) {
        assertTrue(Duration.between(expected, actual).abs().compareTo(Duration.ofSeconds(5)) < 0,
                () -> "expected " + expected + " but was " + actual);
    }

    /** Initialize-typed so {@link DelayedTask#run()} skips game-process validation. */
    private static final class ScriptedTask extends DelayedTask {

        private final Runnable body;
        private final LocalDateTime nextRun;
        private String warning;

        private ScriptedTask(AccountDescriptor profile, Runnable body, LocalDateTime nextRun, String warning) {
            super(profile, TpDailyTaskEnum.INITIALIZE);
            this.body = body;
            this.nextRun = nextRun;
            this.warning = warning;
        }

        @Override
        protected void execute() {
            if (warning != null) {
                logRetryableWarning(warning);
            }
            body.run();
            if (nextRun != null) {
                reschedule(nextRun);
            }
        }
    }

    private static final class CooldownQueue extends TaskQueue {

        private CooldownQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected boolean stopBlockedGameProcess(DelayedTask task) {
            return true;
        }

        @Override
        protected void releaseEmulatorSlotLease() {
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
        }
    }
}
