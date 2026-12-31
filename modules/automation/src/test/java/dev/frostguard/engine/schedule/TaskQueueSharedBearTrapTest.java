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
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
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
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.service.ProfileService;

/** Three emulators share two slots for one Bear Trap. */
class TaskQueueSharedBearTrapTest {

    private final Instant activation = Instant.now().truncatedTo(ChronoUnit.MINUTES).plus(Duration.ofMinutes(15));
    private final MovableClock clock = new MovableClock(Instant.now());
    private final List<AccountDescriptor> accounts = new ArrayList<>();
    private final Map<Long, SlotQueue> queues = new HashMap<>();

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @BeforeEach
    void open() {
        for (int i = 0; i < 3; i++) {
            AccountDescriptor account = account(50L - i);
            accounts.add(account);
            SlotQueue queue = new SlotQueue(account);
            queue.slotUrgency.useClock(clock);
            queues.put(account.getId(), queue);
        }
        share(2);
    }

    @AfterEach
    void restore() {
        BearTrapTurns.reset();
    }

    @Test
    void onlyAsManyAccountsAsSlotsTakeATurn() {
        assertTrue(BearTrapTurns.sharesSlots(accounts.get(0)));
        assertFalse(queue(0).waitingForAnotherProfile());
        assertFalse(queue(1).waitingForAnotherProfile());
        assertTrue(queue(2).waitingForAnotherProfile());

        AccountDescriptor sibling = new AccountDescriptor(999_999L, "sibling",
                accounts.get(2).getEmulatorNumber(), true, 1L, 30L);
        assertTrue(new SlotQueue(sibling).waitingForAnotherProfile(),
                "an ordinary sibling would take the emulator away from the trap");
    }

    @Test
    void emulatorsThatAllFitKeepTheirOwnTurns() {
        share(3);
        assertFalse(BearTrapTurns.sharesSlots(accounts.get(0)));
        for (AccountDescriptor account : accounts) {
            assertTrue(BearTrapTurns.holdsTurn(account));
        }
    }

    @Test
    void anAccountVisitingOutsideItsHoursDoesNotShareSlots() {
        LocalDateTime start = local(activation).plusHours(6);
        DateTimeFormatter hours = DateTimeFormatter.ofPattern("HH:mm");
        String closed = hours.format(start) + "-" + hours.format(start.plusHours(1));
        AccountDescriptor visitor = accounts.get(2);
        visitor.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, closed);
        visitor.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKEND_STRING, closed);
        visitor.setConfig(ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, true);

        assertFalse(BearTrapTurns.sharesSlots(accounts.get(0)), "the other two fit into two slots");
        assertTrue(BearTrapTurns.holdsTurn(visitor));
    }

    @Test
    void theTurnStartsTheTrapTaskAndTheNextAccountGetsTheSlot() {
        // Saved for the configured preparation start, as after the previous trap.
        TrapTask trap = new TrapTask(accounts.get(0), local(activation.minus(Duration.ofMinutes(10))));
        queue(0).enqueue(trap);
        queue(0).statusModel.setIdleTimeExceeded(true);

        queue(0).runSchedulerTick();
        queue(0).runSchedulerTick();
        assertEquals(1, trap.runs);
        assertTrue(BearTrapTurns.holdsTurn(accounts.get(2)));

        queue(0).runSchedulerTick();
        assertFalse(queue(0).holdsSlot());
        assertEquals(List.of("acquire", "close", "release"), queue(0).events);
        assertEquals(1, trap.runs, "the account waits for its next turn");
    }

    @Test
    void anAccountWithoutATurnReleasesTheSlotItHolds() {
        assertTrue(BearTrapTurns.holdsTurn(accounts.get(0)));
        queue(2).noteSessionStarted(LocalDateTime.now());

        queue(2).runSchedulerTick();

        assertEquals(List.of("close", "release"), queue(2).events);
    }

    @Test
    void ordinaryProfilesFreeOneSlotPerWaitingAccount() {
        List<SlotQueue> ordinary = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            SlotQueue queue = new SlotQueue(new AccountDescriptor(800_000L + i, "ordinary" + i,
                    "ordinary" + i, true, 1L, 30L));
            queue.noteSessionStarted(LocalDateTime.now());
            ordinary.add(queue);
            queue.runSchedulerTick();
        }
        assertEquals(List.of("close", "release"), ordinary.get(0).events);
        assertEquals(List.of("close", "release"), ordinary.get(1).events);
        assertEquals(List.of(), ordinary.get(2).events, "only two accounts are waiting");
    }

    @Test
    void everyVisitGoesAheadInTheSlotQueue() {
        queue(0).enqueue(new TrapTask(accounts.get(0), local(activation)));
        for (int visit = 0; visit <= UrgentSlotAllowance.LIMIT; visit++) {
            assertEquals(SlotUrgency.BEAR_TRAP, queue(0).slotUrgency.current());
            queue(0).slotUrgency.granted(SlotUrgency.BEAR_TRAP);
        }
    }

    @Test
    void manyAccountsPrepareEarlierAndPauseOtherTasks() {
        for (long id = 0; id < 11; id++) {
            accounts.add(configure(new AccountDescriptor(900_000L + id, "extra" + id, "extra" + id, true, 1L, 30L)));
        }
        share(4);
        Instant arrival = activation.minus(Duration.ofMinutes(28));
        AccountDescriptor account = accounts.get(0);

        Clock before = Clock.fixed(arrival.minusSeconds(60), ZoneOffset.UTC);
        var plan = BearTrapParticipationSchedule.resolve(account, before, ZoneId.systemDefault()).orElseThrow();
        assertEquals(local(arrival), plan.nextRun());
        assertFalse(BearTrapProtectionPolicy.evaluateTask(account, TpDailyTaskEnum.GATHER_RESOURCES, before).blocked());

        var paused = BearTrapProtectionPolicy.evaluateTask(account, TpDailyTaskEnum.GATHER_RESOURCES,
                Clock.fixed(arrival.plusSeconds(60), ZoneOffset.UTC));
        assertTrue(paused.blocked());
        assertEquals(activation.plus(Duration.ofMinutes(30)).plusSeconds(5), paused.releaseAt());
    }

    @Test
    void deferredPetsAreRememberedAcrossVisitsInBothOrders() {
        for (int slots : new int[] {2, 3}) {
            share(slots);
            AccountDescriptor account = accounts.get(0);
            assertTrue(BearTrapTurns.holdsTurn(account));
            assertFalse(BearTrapTurns.petsPending(account));
            BearTrapTurns.begin(account);
            BearTrapTurns.petsPending(account, true);
            BearTrapTurns.prepared(account);
            BearTrapTurns.finish(account);
            assertTrue(BearTrapTurns.petsPending(account));
            assertFalse(BearTrapTurns.petsPending(accounts.get(1)));
            BearTrapTurns.petsPending(account, false);
            assertFalse(BearTrapTurns.petsPending(account));

            BearTrapTurns.troopsReturning(account, true);
            assertTrue(BearTrapTurns.troopsReturning(account));
            assertFalse(BearTrapTurns.troopsReturning(accounts.get(1)));
        }
    }

    @Test
    void theQueuedTaskFollowsTheChosenTrap() {
        Instant later = activation.plus(Duration.ofHours(10));
        Instant sooner = activation.plus(Duration.ofHours(5));
        // Not stored, so that the queue keeps the settings changed here.
        AccountDescriptor account = configure(new AccountDescriptor(700_000L, "chooser", "chooser", true, 1L, 30L));
        accounts.add(account);
        SlotQueue queue = new SlotQueue(account);
        queues.put(account.getId(), queue);
        setTrap(account, later);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(LocalDateTime.ofInstant(sooner, ZoneOffset.UTC)));
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, "AUTO");
        TrapTask trap = new TrapTask(account, local(later));
        queue.enqueue(trap);
        queue.statusModel.setIdleTimeExceeded(true);

        queue.runSchedulerTick();

        assertEquals(local(sooner.minus(Duration.ofMinutes(18))), trap.getScheduled());
        assertEquals(0, trap.runs);
        assertFalse(BearTrapChoices.locked(account, 2, sooner), "planning alone locks nothing");
    }

    @Test
    void afterTheTrapAnIdleAccountPlansTheNextOneWithoutStarting() {
        Instant past = activation.minus(Duration.ofMinutes(50));
        accounts.forEach(account -> setTrap(account, past));
        ProfileRosterCache.invalidate();
        ProfileRosterCache.accounts().stream()
                .filter(stored -> queues.containsKey(stored.getId()))
                .forEach(stored -> setTrap(stored, past));
        clock.now = past;
        assertTrue(BearTrapTurns.holdsTurn(accounts.get(0)));
        BearTrapTurns.begin(accounts.get(0));
        TrapTask trap = new TrapTask(accounts.get(0), LocalDateTime.now().minusMinutes(1));
        queue(0).enqueue(trap);
        queue(0).statusModel.setIdleTimeExceeded(true);

        clock.now = Instant.now();
        queue(0).runSchedulerTick();

        assertEquals(local(past.plus(Duration.ofDays(2)).minus(Duration.ofMinutes(18))), trap.getScheduled());
        assertEquals(0, trap.runs);
        assertEquals(List.of(), queue(0).events);
        assertFalse(BearTrapTurns.leave(accounts.get(0)), "cleanup happens once");
    }

    private void share(int slots) {
        BearTrapTurns.useForTest(clock, () -> accounts, account -> true,
                account -> queues.containsKey(account.getId()) && queues.get(account.getId()).holdsSlot(), slots);
    }

    private SlotQueue queue(int index) {
        return queues.get(accounts.get(index).getId());
    }

    private AccountDescriptor account(long priority) {
        AccountDescriptor account = configure(new AccountDescriptor(
                null, "Shared " + UUID.randomUUID(), "shared-" + UUID.randomUUID(), true, priority, 30L));
        assertTrue(ProfileService.obtain().createAccount(account));
        return account;
    }

    private AccountDescriptor configure(AccountDescriptor account) {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, false);
        account.setConfig(ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL, false);
        setTrap(account, activation);
        return account;
    }

    private static void setTrap(AccountDescriptor account, Instant at) {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(LocalDateTime.ofInstant(at, ZoneOffset.UTC)));
    }

    private static LocalDateTime local(Instant at) {
        return LocalDateTime.ofInstant(at, ZoneId.systemDefault());
    }

    private final class TrapTask extends DelayedTask {
        private int runs;

        private TrapTask(AccountDescriptor profile, LocalDateTime at) {
            super(profile, TpDailyTaskEnum.BEAR_TRAP);
            setRecurring(true);
            reschedule(at);
        }

        @Override
        public void run() {
            runs++;
            BearTrapTurns.begin(profile);
            BearTrapTurns.prepared(profile);
            BearTrapTurns.finish(profile);
            reschedule(LocalDateTime.now());
        }

        @Override
        protected void execute() {
        }
    }

    private static final class SlotQueue extends TaskQueue {
        private final List<String> events = new ArrayList<>();

        private SlotQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        DelayedTask createIdleWakeInitializeTask() {
            return new DelayedTask(getProfile(), TpDailyTaskEnum.INITIALIZE) {
                @Override
                public void run() {
                    setRecurring(false);
                }

                @Override
                protected void execute() {
                }
            };
        }

        @Override
        protected void acquireSlot() {
            events.add("acquire");
            markSlotAcquired();
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            events.add("close");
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
