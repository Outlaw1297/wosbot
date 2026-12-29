package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.service.ProfileService;

/** The queue of each account must follow the turn order, also when a sign-in hangs. */
class TaskQueueBearTrapTurnTest {

    private final MovableClock clock = new MovableClock(Instant.now());
    private AccountDescriptor first;
    private AccountDescriptor second;

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @BeforeEach
    void openTheTrap() {
        first = account(50L);
        second = account(10L);
        BearTrapTurns.useForTest(clock, () -> List.of(second, first), account -> true);
    }

    @AfterEach
    void restore() {
        BearTrapTurns.reset();
    }

    @Test
    void onlyTheAccountWhoseTurnItIsMayTakeTheEmulator() {
        TurnQueue firstQueue = new TurnQueue(first);
        TurnQueue secondQueue = new TurnQueue(second);

        assertFalse(firstQueue.waitingForAnotherProfile());
        assertTrue(secondQueue.waitingForAnotherProfile());
        assertTrue(BearTrapParticipationSchedule.shouldClaimEmulatorNow(first));
        assertFalse(BearTrapParticipationSchedule.shouldClaimEmulatorNow(second));

        BearTrapTurns.begin(first);
        BearTrapTurns.finish(first);

        assertTrue(firstQueue.waitingForAnotherProfile());
        assertFalse(secondQueue.waitingForAnotherProfile());
        assertTrue(BearTrapParticipationSchedule.shouldClaimEmulatorNow(second));
    }

    @Test
    void anAccountThatStillHoldsTheDeviceIsNotBlockedFromHandingItOver() {
        TurnQueue queue = new TurnQueue(second);
        queue.noteSessionStarted(LocalDateTime.now());

        assertFalse(queue.waitingForAnotherProfile());
    }

    @Test
    void aHangingSignInIsStoppedAndKeepsTheLeaseForTheHandover() {
        assertTrue(BearTrapTurns.holdsTurn(first));
        BearTrapTurns.begin(first);
        BearTrapTurns.finish(first);
        TurnQueue queue = new TurnQueue(second);
        HangingInitialize signIn = new HangingInitialize(second);
        queue.enqueue(signIn);
        queue.statusModel.setIdleTimeExceeded(true);

        queue.runSchedulerTick();

        assertEquals(1, signIn.runs);
        assertEquals(1, queue.gameStops, "the next account starts from a clean game");
        assertEquals(0, queue.releases, "the lease goes to the next account, not to another emulator");
        assertTrue(BearTrapTurns.holdsTurn(first));
    }

    @Test
    void timePlayedBeforeTheTrapDoesNotEndTheTurn() {
        TurnQueue queue = new TurnQueue(first);
        queue.noteSessionStarted(LocalDateTime.now().minusHours(2));

        queue.runSchedulerTick();

        assertEquals(0, queue.releases);
        assertTrue(BearTrapTurns.holdsTurn(first));

        clock.move(Duration.ofMinutes(31));
        queue.runSchedulerTick();
        assertTrue(queue.releases > 0, "the limit applies again after the trap");
    }

    @Test
    void anIdleAccountStillArrivesOnTime() {
        TurnQueue queue = new TurnQueue(first);
        LocalDateTime arrival = LocalDateTime.now().plusMinutes(5).withNano(0);
        DelayedTask trap = new DelayedTask(first, TpDailyTaskEnum.BEAR_TRAP) {
            @Override
            protected void execute() {
            }
        };
        trap.reschedule(arrival);
        queue.enqueue(trap);

        queue.deferNextTaskForTurn(15, LocalDateTime.now());

        assertEquals(arrival, trap.getScheduled());
    }

    @Test
    void otherTasksWaitUntilTheTrapIsOver() {
        assertTrue(BearTrapProtectionPolicy.evaluateTask(
                first, TpDailyTaskEnum.GATHER_RESOURCES, clock).blocked());
        assertFalse(BearTrapProtectionPolicy.evaluateTask(
                first, TpDailyTaskEnum.INITIALIZE, clock).blocked());

        clock.move(Duration.ofMinutes(31));
        assertFalse(BearTrapProtectionPolicy.evaluateTask(
                first, TpDailyTaskEnum.GATHER_RESOURCES, clock).blocked());
    }

    @Test
    void turnsAreOffWithoutTheSettingAndOutsideTheTrap() {
        second.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, false);
        assertFalse(BearTrapTurns.peerReady(first));

        clock.move(Duration.ofMinutes(31));
        assertTrue(BearTrapTurns.holder(first.getEmulatorNumber()).isEmpty());
        assertFalse(new TurnQueue(first).waitingForAnotherProfile());
    }

    private AccountDescriptor account(long priority) {
        AccountDescriptor account = new AccountDescriptor(
                null, "Turn " + UUID.randomUUID(), "turns-test", true, priority, 30L);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(
                        LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC)));
        ProfileService.obtain().createAccount(account);
        return account;
    }

    private final class HangingInitialize extends DelayedTask {
        private int runs;

        private HangingInitialize(AccountDescriptor profile) {
            super(profile, TpDailyTaskEnum.INITIALIZE);
            reschedule(LocalDateTime.now());
        }

        @Override
        public void run() {
            runs++;
            checkPreemption();
            clock.move(BearTrapTurnOrder.SIGN_IN_LIMIT.plusSeconds(1));
            checkPreemption();
        }

        @Override
        protected void execute() {
        }
    }

    private static final class TurnQueue extends TaskQueue {
        private int gameStops;
        private int releases;

        private TurnQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected void acquireSlot() {
            markSlotAcquired();
        }

        @Override
        protected boolean stopBlockedGameProcess(DelayedTask task) {
            gameStops++;
            return true;
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            releases++;
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            releases++;
        }

        @Override
        protected void handleIdleTransitions() {
        }

        @Override
        protected void sleepSchedulerTick(long millis) {
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }
    }

    private static final class MovableClock extends Clock {
        private Instant now;

        private MovableClock(Instant now) {
            this.now = now;
        }

        private void move(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return Clock.fixed(now, zone);
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
