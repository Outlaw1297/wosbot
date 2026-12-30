package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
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
import dev.frostguard.data.repository.DailyTaskRepository;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;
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

    /** Live, 22 Dec 2026: 103 tasks stayed parked at midnight after the hours were removed. */
    @Test
    void removingTheHoursReturnsHeldTasksToTheirOwnSchedule() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        CountingTask overdue = queued(queue, profile, TpDailyTaskEnum.INITIALIZE, MONDAY_0300.minusMinutes(5));
        CountingTask soon = queued(queue, profile, TpDailyTaskEnum.DUMMY_TASK, MONDAY_0300.plusHours(1));
        assertTrue(queue.holdOutsideActiveHours());
        assertEquals(MONDAY_0800, overdue.getScheduled());
        assertEquals(MONDAY_0800, soon.getScheduled());

        profile.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, "");

        assertFalse(queue.holdOutsideActiveHours());
        assertEquals(MONDAY_0300.minusMinutes(5), overdue.getScheduled());
        assertEquals(MONDAY_0300.plusHours(1), soon.getScheduled());
        assertEquals(MONDAY_0300.plusHours(1), TaskManagementService.shared().lookupTaskState(
                profile.getId(), TpDailyTaskEnum.DUMMY_TASK.getId(), null).getNextExecutionTime());
    }

    @Test
    void changingTheHoursMovesHeldTasksToTheNewOpening() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        CountingTask overdue = queued(queue, profile, TpDailyTaskEnum.INITIALIZE, MONDAY_0300.minusMinutes(5));
        CountingTask beforeOldOpening = queued(queue, profile, TpDailyTaskEnum.DUMMY_TASK, MONDAY_0800.minusHours(1));
        assertTrue(queue.holdOutsideActiveHours());

        profile.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, "05:00-23:00");

        assertTrue(queue.holdOutsideActiveHours());
        assertEquals(MONDAY_0800.minusHours(3), overdue.getScheduled(), "the 05:00 opening replaces 08:00");
        assertEquals(MONDAY_0800.minusHours(1), beforeOldOpening.getScheduled(), "07:00 is inside the new hours");
    }

    @Test
    void aTaskRescheduledWhileHeldKeepsTheNewerTime() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        CountingTask task = queued(queue, profile, TpDailyTaskEnum.INITIALIZE, MONDAY_0300.minusMinutes(5));
        assertTrue(queue.holdOutsideActiveHours());
        task.reschedule(MONDAY_0800.plusHours(6));

        queue.useActiveHoursClock(Clock.fixed(MONDAY_0800.atZone(ZONE).toInstant(), ZONE));

        assertFalse(queue.holdOutsideActiveHours());
        assertEquals(MONDAY_0800.plusHours(6), task.getScheduled());
    }

    @Test
    void theSavedScheduleStaysTheTasksOwnSoARestartDoesNotKeepItParked() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        LocalDateTime own = MONDAY_0300.minusMinutes(5);
        ScheduleService.obtain().persistNextSchedule(profile, TpDailyTaskEnum.INITIALIZE, own, null);
        ScheduleService.obtain().persistNextSchedule(profile, TpDailyTaskEnum.DUMMY_TASK, own, null);
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        CountingTask heldByTick = queued(queue, profile, TpDailyTaskEnum.INITIALIZE, own);
        assertTrue(queue.holdOutsideActiveHours());
        CountingTask heldAtStart = new CountingTask(profile, null, TpDailyTaskEnum.DUMMY_TASK);
        heldAtStart.reschedule(own);
        assertFalse(queue.executeTask(heldAtStart));

        assertEquals(MONDAY_0800, heldByTick.getScheduled());
        assertEquals(MONDAY_0800, heldAtStart.getScheduled());
        for (TpDailyTaskEnum type : List.of(TpDailyTaskEnum.INITIALIZE, TpDailyTaskEnum.DUMMY_TASK)) {
            assertEquals(own, DailyTaskRepository.getRepository()
                    .findByAccountIdAndTaskType(profile.getId(), type).getNextRunAt(), type.name());
        }
    }

    /** The trap opens Monday 04:00, so with the default 10 minutes of preparation the visit starts 03:50. */
    @Test
    void aBearTrapVisitRunsOnlyTheTrapAndThenClosesUntilTheHours() {
        AccountDescriptor profile = persistedProfile("08:00-23:00");
        LocalDateTime trap = MONDAY_0300.plusHours(1);
        LocalDateTime arrival = trap.minusMinutes(10);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(
                        trap.atZone(ZONE).withZoneSameInstant(ZoneOffset.UTC)));
        HeldQueue queue = new HeldQueue(profile, MONDAY_0300);
        LocalDateTime overdue = MONDAY_0300.minusMinutes(5);
        CountingTask signIn = queued(queue, profile, TpDailyTaskEnum.INITIALIZE, overdue);
        CountingTask other = queued(queue, profile, TpDailyTaskEnum.DUMMY_TASK, overdue);
        CountingTask bear = queued(queue, profile, TpDailyTaskEnum.BEAR_TRAP, arrival);

        assertTrue(queue.holdOutsideActiveHours(), "closed until the visit");
        assertEquals(arrival, signIn.getScheduled());
        assertEquals(arrival, bear.getScheduled());
        assertEquals(MONDAY_0800, other.getScheduled());

        queue.useActiveHoursClock(Clock.fixed(arrival.atZone(ZONE).toInstant(), ZONE));
        assertFalse(queue.holdOutsideActiveHours(), "open for the trap");
        assertEquals(overdue, signIn.getScheduled(), "the sign-in is due");
        assertEquals(arrival, bear.getScheduled(), "the trap is due");
        assertEquals(MONDAY_0800, other.getScheduled(), "nothing else is");
        CountingTask startedDuringTheTrap = new CountingTask(profile, null, TpDailyTaskEnum.DUMMY_TASK);
        startedDuringTheTrap.reschedule(overdue);
        assertFalse(queue.executeTask(startedDuringTheTrap));
        assertEquals(0, startedDuringTheTrap.runs.get());

        queue.useActiveHoursClock(Clock.fixed(trap.plusMinutes(31).atZone(ZONE).toInstant(), ZONE));
        assertTrue(queue.holdOutsideActiveHours(), "closed when the trap ends");
        assertEquals(MONDAY_0800, signIn.getScheduled());
        assertEquals(MONDAY_0800, other.getScheduled());

        queue.useActiveHoursClock(Clock.fixed(MONDAY_0800.atZone(ZONE).toInstant(), ZONE));
        assertFalse(queue.holdOutsideActiveHours());
        assertEquals(overdue, other.getScheduled(), "due as it would have been");
    }

    private static CountingTask queued(TaskQueue queue, AccountDescriptor profile, TpDailyTaskEnum type,
            LocalDateTime scheduled) {
        CountingTask task = new CountingTask(profile, null, type);
        task.reschedule(scheduled);
        queue.enqueue(task);
        return task;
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
