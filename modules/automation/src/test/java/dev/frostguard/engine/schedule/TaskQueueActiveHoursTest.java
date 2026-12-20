package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.TaskStateData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.TaskManagementService;
import dev.frostguard.engine.service.TaskRunHistoryService;

class TaskQueueActiveHoursTest {

    private static final ZoneId ZONE = ZoneId.systemDefault();
    // Monday 03:00, before an 08:00-23:00 weekday window.
    private static final LocalDateTime MONDAY_0300 = LocalDateTime.of(2026, 12, 21, 3, 0);
    private static final LocalDateTime MONDAY_0800 = LocalDateTime.of(2026, 12, 21, 8, 0);

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void taskDueOutsideActiveHoursDoesNotRunAndMovesToTheOpening() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        CountingTask task = new CountingTask(profile, MONDAY_0300.plusHours(4));
        task.reschedule(MONDAY_0300.minusMinutes(1));
        TaskQueue queue = new HeldQueue(profile, MONDAY_0300);

        assertFalse(queue.executeTask(task));

        assertEquals(0, task.runs.get(), "the task body must not run outside active hours");
        assertEquals(MONDAY_0800, task.getScheduled());
        assertTrue(TaskRunHistoryService.obtain().recent(profile.getId(), 5).isEmpty(),
                "a deferral is not a run");
        TaskStateData state = TaskManagementService.shared().lookupTaskState(
                profile.getId(), TpDailyTaskEnum.INITIALIZE.getId(), null);
        assertNull(state == null ? null : state.getLastExecutionTime(),
                "a deferral must not record an execution");
        assertEquals(List.of(TpDailyTaskEnum.INITIALIZE), queue.getNextQueuedTaskTypes(5),
                "the deferred task stays queued");
    }

    @Test
    void taskInsideActiveHoursRunsNormally() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        LocalDateTime nextRun = LocalDateTime.now().plusHours(2).withNano(0);
        CountingTask task = new CountingTask(profile, nextRun);

        assertTrue(new HeldQueue(profile, MONDAY_0800.plusHours(1)).executeTask(task));

        assertEquals(1, task.runs.get());
        assertEquals(nextRun, task.getScheduled());
    }

    @Test
    void tickOutsideActiveHoursDefersOnlyTasksDueBeforeTheOpening() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        CountingTask due = new CountingTask(profile, null);
        due.reschedule(MONDAY_0300.minusMinutes(5));
        CountingTask later = new CountingTask(profile, null, TpDailyTaskEnum.DUMMY_TASK);
        LocalDateTime afterOpening = MONDAY_0800.plusHours(3);
        later.reschedule(afterOpening);
        queue.enqueue(due);
        queue.enqueue(later);

        assertTrue(queue.holdOutsideActiveHours());

        assertEquals(MONDAY_0800, due.getScheduled());
        assertEquals(afterOpening, later.getScheduled());
        assertEquals(0, due.runs.get() + later.runs.get());
    }

    @Test
    void tickInsideActiveHoursIsNotHeld() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        HeldQueue queue = new HeldQueue(profile, MONDAY_0800);
        CountingTask due = new CountingTask(profile, null);
        LocalDateTime scheduled = MONDAY_0800.minusMinutes(5);
        due.reschedule(scheduled);
        queue.enqueue(due);

        assertFalse(queue.holdOutsideActiveHours());
        assertEquals(scheduled, due.getScheduled());
    }

    private static AccountDescriptor persistedProfile(String weekdayWindow) {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Active hours " + UUID.randomUUID(), "0", false, 100L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        profile.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, weekdayWindow);
        return profile;
    }

    private static final class HeldQueue extends TaskQueue {

        private HeldQueue(AccountDescriptor profile, LocalDateTime now) {
            super(profile);
            useActiveHoursClock(Clock.fixed(now.atZone(ZONE).toInstant(), ZONE));
        }

        @Override
        protected void sleepSchedulerTick(long millis) {
        }

        @Override
        protected void releaseEmulatorSlotLease() {
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
        }
    }

    /** Initialize-typed by default so {@link DelayedTask#run()} skips game-process validation. */
    private static final class CountingTask extends DelayedTask {

        private final AtomicInteger runs = new AtomicInteger();
        private final LocalDateTime nextRun;

        private CountingTask(AccountDescriptor profile, LocalDateTime nextRun) {
            this(profile, nextRun, TpDailyTaskEnum.INITIALIZE);
        }

        private CountingTask(AccountDescriptor profile, LocalDateTime nextRun, TpDailyTaskEnum type) {
            super(profile, type);
            this.nextRun = nextRun;
        }

        @Override
        protected void execute() {
            runs.incrementAndGet();
            if (nextRun != null) {
                reschedule(nextRun);
            }
        }
    }
}
