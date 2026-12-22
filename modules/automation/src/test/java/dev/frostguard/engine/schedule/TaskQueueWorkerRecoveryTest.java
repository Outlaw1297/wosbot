package dev.frostguard.engine.schedule;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live, 2026-12-21 19:51:01: one queue's worker ended inside an idle tick without a log line. The
 * sibling handed it emulator 1 at 19:51:33 and waited for its turn until the bot was restarted.
 */
class TaskQueueWorkerRecoveryTest {

    private final List<FaultyQueue> started = new ArrayList<>();

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @AfterEach
    void stopQueues() {
        started.forEach(TaskQueue::stop);
    }

    @Test
    void keepsRunningTasksAfterUnexpectedErrorsInTheSchedulerLoop() throws Exception {
        AccountDescriptor profile = enabledProfile("solo");
        FaultyQueue queue = new FaultyQueue(profile);
        queue.acquireFailures.set(2);
        RecordingTask due = new RecordingTask(profile, LocalDateTime.now().minusMinutes(1));
        queue.enqueue(due);

        start(queue);

        assertTrue(due.executed.await(20, TimeUnit.SECONDS), "the due task must still run");
        assertTrue(queue.hasLiveExecutor(), "an unexpected error must not end the worker");
        assertEquals(List.of(Duration.ofSeconds(1), Duration.ofSeconds(2)), queue.retryDelays);
        assertTrue(queue.canTakeTurn(), "two failures are treated as transient");
    }

    @Test
    void releasesTheEmulatorAndGivesUpItsTurnWhileTheLoopKeepsFailing() throws Exception {
        AccountDescriptor profile = enabledProfile("solo");
        FaultyQueue queue = new FaultyQueue(profile);
        queue.failIdleTicks = true;
        LocalDateTime later = LocalDateTime.now().plusHours(1).withNano(0);
        RecordingTask next = new RecordingTask(profile, later);
        queue.enqueue(next);

        start(queue);

        assertTrue(queue.released.await(20, TimeUnit.SECONDS), "a failing queue must free the emulator");
        assertTrue(queue.hasLiveExecutor());
        assertEquals(List.of("acquire", "close", "release"), queue.events.subList(0, 3));
        assertEquals(later, next.getScheduled(), "scheduler errors must not move a future task");
        assertEquals(1, next.executed.getCount(), "the task is not run before it is due");

        AccountDescriptor broken = enabledProfile("solo");
        FaultyQueue alwaysFailing = new FaultyQueue(broken);
        alwaysFailing.acquireFailures.set(Integer.MAX_VALUE);
        start(alwaysFailing);
        assertTrue(alwaysFailing.thirdFailure.await(20, TimeUnit.SECONDS));
        assertTrue(alwaysFailing.isActive());
        assertFalse(alwaysFailing.canTakeTurn(), "siblings must not wait for a queue that keeps failing");
    }

    @Test
    void keepsATaskThatWasTakenOffTheQueueWhenItsRunFailedToStart() throws Exception {
        AccountDescriptor profile = enabledProfile("solo");
        FaultyQueue queue = new FaultyQueue(profile);
        queue.failNextDispatch = true;
        RecordingTask due = new RecordingTask(profile, LocalDateTime.now().minusMinutes(1));
        queue.enqueue(due);
        LocalDateTime before = LocalDateTime.now();

        start(queue);

        assertTrue(queue.firstFailure.await(20, TimeUnit.SECONDS));
        assertEquals(due.getScheduled(), queue.peekEarliestTaskDueBy(LocalDateTime.now().plusMinutes(10))
                .orElseThrow(() -> new AssertionError("the claimed task must return to the queue")).scheduledAt());
        assertEquals(1, due.executed.getCount());
        assertFalse(due.getScheduled().isBefore(before.plusMinutes(5)), "retry after the unhandled-error delay");
        assertTrue(due.getScheduled().isBefore(LocalDateTime.now().plusMinutes(6)));
        assertNull(due.getLastExecutionTime(), "an unknown outcome is not recorded as a run");
    }

    @Test
    void doesNotWaitForAProfileWhoseWorkerHasEnded() {
        String emulator = "recovery-" + UUID.randomUUID();
        AccountDescriptor waiting = enabledProfile(emulator);
        AccountDescriptor dead = enabledProfile(emulator);
        TaskQueue deadQueue = registeredQueue(dead);
        deadQueue.statusModel.setRunning(true);
        deadQueue.enqueue(new RecordingTask(dead, LocalDateTime.now().minusMinutes(1)));
        assertTrue(deadQueue.isActive());
        assertFalse(deadQueue.hasLiveExecutor());

        FaultyQueue queue = new FaultyQueue(waiting);
        EmulatorRotations.forEmulator(emulator).finishedPass(waiting.getId());

        assertFalse(queue.waitingForAnotherProfile());
        deadQueue.statusModel.setRunning(false);
    }

    @Test
    void closesTheEmulatorInsteadOfHandingItToAProfileWhoseWorkerHasEnded() {
        String emulator = "recovery-" + UUID.randomUUID();
        AccountDescriptor holder = enabledProfile(emulator);
        AccountDescriptor dead = enabledProfile(emulator);
        TaskQueue deadQueue = registeredQueue(dead);
        deadQueue.statusModel.setRunning(true);
        deadQueue.enqueue(new RecordingTask(dead, LocalDateTime.now().plusSeconds(50)));

        FaultyQueue queue = new FaultyQueue(holder);
        queue.enqueue(new RecordingTask(holder, LocalDateTime.now().plusHours(1)));
        queue.noteSessionStarted(LocalDateTime.now().minusMinutes(1));

        queue.handleIdleTransitions();

        assertEquals(List.of("close", "release"), queue.events);
        deadQueue.statusModel.setRunning(false);
    }

    @Test
    void retryDelayGrowsToOneMinute() {
        assertEquals(Duration.ofSeconds(1), SchedulerFailurePolicy.retryDelay(1));
        assertEquals(Duration.ofSeconds(4), SchedulerFailurePolicy.retryDelay(3));
        assertEquals(Duration.ofMinutes(1), SchedulerFailurePolicy.retryDelay(7));
        assertEquals(Duration.ofMinutes(1), SchedulerFailurePolicy.retryDelay(Integer.MAX_VALUE));
        assertFalse(SchedulerFailurePolicy.mustYield(2));
        assertTrue(SchedulerFailurePolicy.mustYield(3));
    }

    private void start(FaultyQueue queue) {
        started.add(queue);
        queue.start();
    }

    private static TaskQueue registeredQueue(AccountDescriptor profile) {
        TaskDispatcher dispatcher = ScheduleService.obtain().getCoordinator();
        dispatcher.registerAccount(profile);
        return dispatcher.getQueue(profile.getId());
    }

    private static AccountDescriptor enabledProfile(String emulator) {
        String device = emulator.equals("solo") ? "recovery-" + UUID.randomUUID() : emulator;
        AccountDescriptor profile = new AccountDescriptor(
                null, "Worker recovery " + UUID.randomUUID(), device, true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        ProfileRosterCache.invalidate();
        return profile;
    }

    private static final class RecordingTask extends DelayedTask {
        private final CountDownLatch executed = new CountDownLatch(1);

        private RecordingTask(AccountDescriptor profile, LocalDateTime scheduledAt) {
            super(profile, TpDailyTaskEnum.HERO_RECRUITMENT);
            reschedule(scheduledAt);
        }

        /** The queue is under test, so the run skips the emulator checks around a real routine. */
        @Override
        public void run() {
            execute();
        }

        @Override
        protected void execute() {
            executed.countDown();
        }
    }

    private static final class FaultyQueue extends TaskQueue {
        private final List<String> events = new CopyOnWriteArrayList<>();
        private final List<Duration> retryDelays = new CopyOnWriteArrayList<>();
        private final AtomicInteger acquireFailures = new AtomicInteger();
        private final CountDownLatch released = new CountDownLatch(1);
        private final CountDownLatch firstFailure = new CountDownLatch(1);
        private final CountDownLatch thirdFailure = new CountDownLatch(3);
        private volatile boolean failIdleTicks;
        private volatile boolean failNextDispatch;

        private FaultyQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected void acquireSlot() {
            if (acquireFailures.getAndUpdate(left -> left > 0 ? left - 1 : 0) > 0) {
                throw new NoClassDefFoundError("simulated error, not an Exception");
            }
            events.add("acquire");
            markSlotAcquired();
        }

        @Override
        boolean executeTask(DelayedTask task) {
            if (failNextDispatch) {
                failNextDispatch = false;
                throw new IllegalStateException("simulated failure before the task started");
            }
            return super.executeTask(task);
        }

        @Override
        protected void handleIdleTransitions() {
            if (failIdleTicks) {
                throw new IllegalStateException("simulated idle failure");
            }
            super.handleIdleTransitions();
        }

        @Override
        protected void sleepAfterTickFailure(Duration delay) {
            retryDelays.add(delay);
            firstFailure.countDown();
            thirdFailure.countDown();
            super.sleepAfterTickFailure(Duration.ofMillis(20));
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
            noteSessionStarted(null);
            released.countDown();
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            events.add("close");
        }

        @Override
        protected boolean otherEmulatorDemand() {
            return false;
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }
    }
}
