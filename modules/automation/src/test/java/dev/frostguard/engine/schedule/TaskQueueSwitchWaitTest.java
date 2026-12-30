package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;

/** Two accounts share one emulator. The holder has finished its tasks, the peer has some that are due. */
class TaskQueueSwitchWaitTest {

    private static final TpDailyTaskEnum ROUTINE = TpDailyTaskEnum.STOREHOUSE_CHEST;

    private final String emulator = "switch-" + UUID.randomUUID();
    private WaitQueue holder;
    private WaitQueue peer;

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
        DelayedTaskRegistry.registerFactory(
                (type, profile) -> new CountedTask(profile, type, LocalDateTime.now()));
    }

    @AfterAll
    static void removeTestTasks() {
        DelayedTaskRegistry.registerFactory(null);
    }

    @BeforeEach
    void signInTheHolder() {
        holder = register(false);
        peer = register(true);
        peer.start();
        peer.dequeue(TpDailyTaskEnum.INITIALIZE);
        peer.noteSessionStarted(null);
        holder.enqueue(new CountedTask(holder.getProfile(), ROUTINE, LocalDateTime.now().plusHours(3)));
        holder.noteSessionStarted(LocalDateTime.now().minusMinutes(1));
    }

    @AfterEach
    void stopPeer() {
        peer.stop();
    }

    @Test
    void staysSignedInWhileARoutineTaskOfAnotherAccountWaits() {
        peer.enqueue(task(peer, ROUTINE, 5));

        holder.handleIdleTransitions();

        assertStaysSignedIn();
        assertFalse(peer.passStillOpen(), "a waiting task must not block the rotation");
    }

    @Test
    void changesAccountsWhenATaskHasWaitedLongEnough() {
        peer.enqueue(task(peer, ROUTINE, 16));

        holder.handleIdleTransitions();

        assertHandedOver();
    }

    @Test
    void changesAccountsAtOnceForAnUrgentTask() {
        peer.enqueue(task(peer, ROUTINE, 1));
        peer.enqueue(task(peer, TpDailyTaskEnum.EVENT_POLAR_TERROR, 0));

        holder.handleIdleTransitions();

        assertHandedOver();
    }

    @Test
    void changesAccountsAtOnceWithoutAWait() {
        holder.wait = Duration.ZERO;
        peer.wait = Duration.ZERO;
        peer.enqueue(task(peer, ROUTINE, 0));

        holder.handleIdleTransitions();

        assertHandedOver();
    }

    @Test
    void closesTheEmulatorWhenNothingComesUpWithinTheWait() {
        peer.enqueue(task(peer, ROUTINE, -60));

        holder.handleIdleTransitions();

        assertEquals(List.of("close", "release"), holder.events);
    }

    @Test
    void staysSignedInForItsOwnNextTaskWithoutMovingIt() {
        CountedTask own = task(holder, TpDailyTaskEnum.DAILY_MISSIONS, -10);
        LocalDateTime due = own.getScheduled();
        holder.enqueue(own);

        holder.handleIdleTransitions();

        assertStaysSignedIn();
        assertEquals(due, own.getScheduled());
        assertEquals(0, own.runs);
    }

    @Test
    void freesTheSlotForAnotherEmulatorWhileTasksGather() {
        peer.enqueue(task(peer, ROUTINE, 5));
        holder.otherEmulatorDemand = true;

        holder.handleIdleTransitions();

        assertEquals(List.of("close", "release"), holder.events);
    }

    @Test
    void theTurnLimitEndsAVisitOnlyWhenSomebodyIsReady() {
        holder.noteSessionStarted(LocalDateTime.now().minusHours(2));
        CountedTask own = task(holder, TpDailyTaskEnum.DAILY_MISSIONS, -10);
        LocalDateTime due = own.getScheduled();
        holder.enqueue(own);
        peer.enqueue(task(peer, ROUTINE, 5));

        holder.runSchedulerTick();

        assertStaysSignedIn();
        assertEquals(due, own.getScheduled(), "its next task must not be pushed out");

        peer.enqueue(task(peer, TpDailyTaskEnum.DAILY_MISSIONS, 20));
        holder.runSchedulerTick();

        assertHandedOver();
    }

    @Test
    void anAccountWithoutTheEmulatorAsksForItOnlyWhenItIsReady() {
        holder.noteSessionStarted(null);
        holder.statusModel.setIdleTimeExceeded(true);
        holder.enqueue(task(holder, TpDailyTaskEnum.DAILY_MISSIONS, 5));

        holder.runSchedulerTick();
        assertEquals(List.of(), holder.events);

        holder.enqueue(task(holder, TpDailyTaskEnum.ALLIANCE_TECH, 20));
        holder.runSchedulerTick();
        assertTrue(holder.events.contains("acquire"));
    }

    @Test
    void aTaskStartedByTheOperatorDoesNotWait() {
        peer.enqueue(task(peer, TpDailyTaskEnum.MAIL_REWARDS, 1));
        assertFalse(peer.passStillOpen());

        peer.runNow(TpDailyTaskEnum.MAIL_REWARDS, true);

        assertTrue(peer.passStillOpen());
    }

    private void assertStaysSignedIn() {
        assertEquals(List.of(), holder.events);
        assertFalse(holder.statusModel.isIdleTimeExceeded());
        assertTrue(holder.passStillOpen());
        assertFalse(peer.isTaskQueued(TpDailyTaskEnum.INITIALIZE));
    }

    private void assertHandedOver() {
        assertFalse(holder.events.contains("close"), "the emulator stays open for the other account");
        assertTrue(holder.statusModel.isIdleTimeExceeded());
        assertTrue(peer.isTaskQueued(TpDailyTaskEnum.INITIALIZE));
    }

    private static CountedTask task(TaskQueue queue, TpDailyTaskEnum type, int minutesOverdue) {
        return new CountedTask(queue.getProfile(), type, LocalDateTime.now().minusMinutes(minutesOverdue));
    }

    private WaitQueue register(boolean standsStill) {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Switch wait " + UUID.randomUUID(), emulator, true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        ProfileRosterCache.invalidate();
        WaitQueue queue = new WaitQueue(profile, standsStill);
        ScheduleService.obtain().getCoordinator().registerQueue(queue);
        return queue;
    }

    private static final class CountedTask extends DelayedTask {

        private int runs;

        private CountedTask(AccountDescriptor profile, TpDailyTaskEnum type, LocalDateTime at) {
            super(profile, type);
            reschedule(at);
        }

        /** The queue is under test, so the run skips the emulator checks around a real routine. */
        @Override
        public void run() {
            execute();
        }

        @Override
        protected void execute() {
            runs++;
            reschedule(LocalDateTime.now().plusHours(5));
        }
    }

    private static final class WaitQueue extends TaskQueue {

        private final List<String> events = new CopyOnWriteArrayList<>();
        private final boolean standsStill;
        private Duration wait = Duration.ofMinutes(15);
        private boolean otherEmulatorDemand;

        private WaitQueue(AccountDescriptor profile, boolean standsStill) {
            super(profile);
            this.standsStill = standsStill;
        }

        @Override
        void runSchedulerTick() {
            if (!standsStill) {
                super.runSchedulerTick();
                return;
            }
            sleepSchedulerTick(20);
        }

        @Override
        protected Duration configuredSwitchWait() {
            return wait;
        }

        @Override
        protected LocalDateTime nextDailyReset() {
            return LocalDateTime.now().plusHours(12);
        }

        @Override
        protected void acquireSlot() {
            events.add("acquire");
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            events.add("close");
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
        }

        @Override
        protected boolean otherEmulatorDemand() {
            return otherEmulatorDemand;
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }
    }
}
