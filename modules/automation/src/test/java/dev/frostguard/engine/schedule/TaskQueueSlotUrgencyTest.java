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
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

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
import dev.frostguard.engine.service.CityShieldService;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;

class TaskQueueSlotUrgencyTest {

    private static final Instant TRAP = Instant.parse("2026-12-30T19:00:00Z");
    private static final Instant ARRIVAL = TRAP.minus(Duration.ofMinutes(18));
    private static final Instant PREPARATION = TRAP.minus(Duration.ofMinutes(10));
    private static final Instant TRAP_END = TRAP.plus(Duration.ofMinutes(30));

    private final MovableClock clock = new MovableClock(TRAP.minus(Duration.ofHours(1)));
    private AccountDescriptor profile;
    private TaskQueue queue;

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @BeforeEach
    void createQueue() {
        CityShieldService.resetForTests(clock);
        profile = new AccountDescriptor(7L, "urgent", "urgency-test", true, 10L, 0L);
        queue = new TaskQueue(profile);
        queue.slotUrgency.useClock(clock);
    }

    @AfterEach
    void restore() {
        BearTrapTurns.reset();
        CityShieldService.resetForTests(null);
    }

    @Test
    void bearTrapIsUrgentFromArrivalUntilTheEnd() {
        enableTrap(profile);
        plan(TpDailyTaskEnum.BEAR_TRAP, ARRIVAL);

        assertEquals(SlotUrgency.NONE, urgencyAt(ARRIVAL.minusSeconds(1)));
        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(ARRIVAL));
        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(TRAP_END.minusSeconds(1)));
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP_END));
    }

    @Test
    void trapScheduledAtPreparationIsUrgentDuringTheEarlyArrival() {
        enableTrap(profile);
        plan(TpDailyTaskEnum.BEAR_TRAP, PREPARATION);

        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(ARRIVAL.plusSeconds(60)));
    }

    @Test
    void trapSettingsAloneDoNotMakeTheProfileUrgent() {
        enableTrap(profile);
        plan(TpDailyTaskEnum.GATHER_RESOURCES, ARRIVAL);
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP), "no Bear Trap task is queued");

        plan(TpDailyTaskEnum.BEAR_TRAP, PREPARATION.plus(Duration.ofDays(2)));
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP), "the task already moved to the next trap");
    }

    @Test
    void disabledTrapOrPrioritySlotStaysInTheNormalOrder() {
        enableTrap(profile);
        plan(TpDailyTaskEnum.BEAR_TRAP, ARRIVAL);

        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, false);
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));

        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, false);
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
    }

    @Test
    void onlyTheAccountWhoseTurnItIsIsUrgent() {
        AccountDescriptor peer = new AccountDescriptor(8L, "peer", "urgency-test", true, 5L, 0L);
        for (AccountDescriptor account : List.of(profile, peer)) {
            enableTrap(account);
            account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        }
        BearTrapTurns.useForTest(clock, () -> List.of(profile, peer), account -> true);
        TaskQueue peerQueue = new TaskQueue(peer);
        peerQueue.slotUrgency.useClock(clock);
        peerQueue.enqueue(task(peer, TpDailyTaskEnum.BEAR_TRAP, ARRIVAL));
        plan(TpDailyTaskEnum.BEAR_TRAP, ARRIVAL);

        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(TRAP));
        assertEquals(SlotUrgency.NONE, peerQueue.slotUrgency.current());

        BearTrapTurns.begin(profile);
        BearTrapTurns.finish(profile);

        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
        assertEquals(SlotUrgency.BEAR_TRAP, peerQueue.slotUrgency.current());
    }

    @Test
    void trapAllowanceIsLimitedPerTrap() {
        enableTrap(profile);
        DelayedTask trap = plan(TpDailyTaskEnum.BEAR_TRAP, ARRIVAL);

        useAllowance(TRAP, SlotUrgency.BEAR_TRAP);
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP.plusSeconds(600)));

        Duration cycle = Duration.ofDays(2);
        trap.reschedule(local(PREPARATION.plus(cycle)));
        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(TRAP.plus(cycle)));
    }

    @Test
    void shieldIsUrgentOnlyWhenItsTaskIsDue() {
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP), "no shield task is queued");

        plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TRAP);

        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP.minus(Duration.ofMinutes(10))));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(TRAP.minusSeconds(50)));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(TRAP.plusSeconds(600)));
    }

    @Test
    void shieldWithEnoughCoverIsNotUrgent() {
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
        plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TRAP);
        clock.now = TRAP;

        CityShieldService.getServices().recordActive(profile.getId(), Duration.ofHours(5));
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));

        CityShieldService.getServices().recordActive(profile.getId(), Duration.ofMinutes(60).plusSeconds(30));
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(TRAP.plusSeconds(31)));
    }

    @Test
    void shieldEventIsUrgentOnlyInsideItsWindow() {
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING, "30-12-2026 19:00");
        plan(TpDailyTaskEnum.CITY_SHIELD_EVENT, TRAP);

        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP.minusSeconds(30)));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(TRAP));
        assertEquals(SlotUrgency.NONE, urgencyAt(Instant.parse("2026-12-31T00:00:00Z")));
    }

    @Test
    void shieldPausedByBearTrapProtectionIsNotUrgent() {
        enableTrap(profile);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, false);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_1_ENABLED_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_1_PAUSE_ALL_TASKS_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
        plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, ARRIVAL);

        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(TRAP_END.plusSeconds(60)));
    }

    @Test
    void failingShieldFallsBackToTheNormalOrderUntilAShieldIsConfirmed() {
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
        plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TRAP);
        useAllowance(TRAP, SlotUrgency.CITY_SHIELD);

        clock.now = TRAP.plus(Duration.ofMinutes(15));
        CityShieldService.getServices().recordActive(profile.getId(), Duration.ofMinutes(20));
        assertEquals(SlotUrgency.NONE, urgencyAt(clock.now), "reading the expiring shield is no renewal");

        CityShieldService.getServices().recordActive(profile.getId(), Duration.ofHours(2));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(clock.now.plus(Duration.ofMinutes(61))));
    }

    @Test
    void failingShieldGetsAnotherChanceLater() {
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
        plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TRAP);
        useAllowance(TRAP, SlotUrgency.CITY_SHIELD);

        Instant recovery = TRAP.plus(UrgentSlotAllowance.SHIELD_RECOVERY);
        assertEquals(SlotUrgency.NONE, urgencyAt(recovery.minusSeconds(1)));
        assertEquals(SlotUrgency.CITY_SHIELD, urgencyAt(recovery));
    }

    @Test
    void pausedProfileAndClosedActiveHoursAreNotUrgent() {
        enableTrap(profile);
        plan(TpDailyTaskEnum.BEAR_TRAP, ARRIVAL);

        queue.pause();
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
        queue.resume();
        assertEquals(SlotUrgency.BEAR_TRAP, urgencyAt(TRAP));

        profile.setConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, "08:00-23:00");
        ZoneId zone = ZoneId.systemDefault();
        queue.useActiveHoursClock(Clock.fixed(
                LocalDateTime.of(2026, 12, 30, 3, 0).atZone(zone).toInstant(), zone));
        assertEquals(SlotUrgency.NONE, urgencyAt(TRAP));
    }

    @Test
    void urgentProfileDoesNotWaitForASiblingOnTheSameEmulator() throws InterruptedException {
        String emulator = "urgency-" + UUID.randomUUID();
        AccountDescriptor siblingProfile = persisted(emulator);
        profile = persisted(emulator);
        queue = new TaskQueue(profile);
        queue.slotUrgency.useClock(clock);
        WaitingQueue sibling = new WaitingQueue(siblingProfile);
        sibling.enqueue(task(siblingProfile, TpDailyTaskEnum.DUMMY_TASK, Instant.now().minusSeconds(60)));
        ScheduleService.obtain().getCoordinator().registerQueue(sibling);
        sibling.start();
        try {
            assertTrue(sibling.waiting.await(20, TimeUnit.SECONDS));
            EmulatorRotations.forEmulator(emulator).finishedPass(profile.getId());
            clock.now = TRAP;
            assertTrue(queue.waitingForAnotherProfile());

            profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);
            plan(TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, TRAP);
            assertFalse(queue.waitingForAnotherProfile());

            useAllowance(TRAP, SlotUrgency.CITY_SHIELD);
            assertFalse(queue.waitingForAnotherProfile(), "the visit that used the allowance still runs");

            EmulatorRotations.forEmulator(emulator).finishedPass(profile.getId());
            assertTrue(queue.waitingForAnotherProfile(), "later attempts wait their turn again");
        } finally {
            sibling.stop();
        }
    }

    private void useAllowance(Instant at, SlotUrgency expected) {
        for (int i = 0; i < UrgentSlotAllowance.LIMIT; i++) {
            assertEquals(expected, urgencyAt(at));
            queue.slotUrgency.granted(expected);
        }
    }

    private SlotUrgency urgencyAt(Instant at) {
        clock.now = at;
        return queue.slotUrgency.current();
    }

    private DelayedTask plan(TpDailyTaskEnum kind, Instant at) {
        DelayedTask task = task(profile, kind, at);
        queue.enqueue(task);
        return task;
    }

    private static void enableTrap(AccountDescriptor account) {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, 8);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PREPARATION_TIME_INT, 10);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm").format(LocalDateTime.ofInstant(TRAP, ZoneOffset.UTC)));
    }

    private static AccountDescriptor persisted(String emulator) {
        AccountDescriptor account = new AccountDescriptor(
                null, "Urgency " + UUID.randomUUID(), emulator, true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(account));
        ProfileRosterCache.invalidate();
        return account;
    }

    private static LocalDateTime local(Instant at) {
        return LocalDateTime.ofInstant(at, ZoneId.systemDefault());
    }

    private static DelayedTask task(AccountDescriptor account, TpDailyTaskEnum kind, Instant at) {
        DelayedTask task = new DelayedTask(account, kind) {
            @Override
            protected void execute() {
            }
        };
        task.reschedule(local(at));
        return task;
    }

    private static final class WaitingQueue extends TaskQueue {
        private final CountDownLatch waiting = new CountDownLatch(1);

        private WaitingQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected void acquireSlot() {
            waiting.countDown();
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }

    private static final class MovableClock extends Clock {
        private volatile Instant now;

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
