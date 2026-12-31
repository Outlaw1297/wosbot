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
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class BearTrapChoicesTest {

    private static final Instant TRAP_1 = Instant.parse("2027-01-01T19:00:00Z");
    private static final Instant TRAP_2 = Instant.parse("2027-01-02T02:30:00Z");

    private final MovableClock clock = new MovableClock();
    private final AccountDescriptor account = new AccountDescriptor(1L, "One", "1", true, 10L, 30L);

    @BeforeEach
    void setUp() {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, "FALLBACK");
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING, "01-01-2027 19:00");
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, "02-01-2027 02:30");
        clock.now = TRAP_1.minus(Duration.ofHours(3));
        restart();
    }

    @AfterEach
    void restore() {
        BearTrapTurns.reset();
    }

    @Test
    void aMissedTrapMovesTheScheduleToTheOtherTrap() {
        assertEquals(local(TRAP_1.minus(Duration.ofMinutes(18))), plan().nextRun());
        BearTrapTurns.rememberChoice(account);

        clock.now = TRAP_1.plus(Duration.ofMinutes(31));
        restart();
        assertEquals(2, plan().trapNumber());
        assertEquals(local(TRAP_2.minus(Duration.ofMinutes(18))), plan().nextRun());

        clock.now = TRAP_2.plusSeconds(60);
        assertEquals(2, BearTrapTurns.window(account).orElseThrow().trap());
        assertTrue(BearTrapTurns.holdsTurn(account));
        var paused = BearTrapProtectionPolicy.evaluateTask(account, TpDailyTaskEnum.GATHER_RESOURCES, clock);
        assertTrue(paused.blocked());
        assertEquals(TRAP_2.plus(Duration.ofMinutes(30)).plusSeconds(5), paused.releaseAt());
    }

    @Test
    void aSentMarchLocksTheAccountAcrossARestart() {
        clock.now = TRAP_1.plusSeconds(60);
        BearTrapTurns.rememberChoice(account);
        BearTrapChoices.lock(account, 1, TRAP_1);

        restart();
        assertTrue(BearTrapChoices.locked(account, 1, TRAP_1));
        clock.now = TRAP_1.plus(Duration.ofMinutes(31));
        assertEquals(1, plan().trapNumber());
        assertEquals(local(TRAP_1.plus(Duration.ofHours(48)).minus(Duration.ofMinutes(18))), plan().nextRun());

        clock.now = TRAP_2.plusSeconds(60);
        assertTrue(BearTrapTurns.window(account).isEmpty());
        assertFalse(BearTrapProtectionPolicy.evaluateTask(account, TpDailyTaskEnum.GATHER_RESOURCES, clock).blocked());
    }

    @Test
    void aRefusedMarchLeavesNoLock() {
        clock.now = TRAP_1.plusSeconds(60);
        BearTrapChoices.lock(account, 1, TRAP_1).run();
        assertFalse(BearTrapChoices.locked(account, 1, TRAP_1));

        BearTrapChoices.lock(account, 1, TRAP_1);
        BearTrapChoices.lock(account, 1, TRAP_1).run();
        assertTrue(BearTrapChoices.locked(account, 1, TRAP_1), "a later refusal does not undo an earlier march");
    }

    @Test
    void noticesWhenBothTrapsAreOpen() {
        assertFalse(BearTrapChoices.otherTrapOpen(account, 1, TRAP_1.plusSeconds(60)));
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, "01-01-2027 19:10");
        assertFalse(BearTrapChoices.otherTrapOpen(account, 1, TRAP_1.plusSeconds(60)));
        assertTrue(BearTrapChoices.otherTrapOpen(account, 1, TRAP_1.plusSeconds(660)));
    }

    @Test
    void withoutTakeTurnsTheSelectedTrapStays() {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, "AUTO");
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, "01-01-2027 18:00");
        assertEquals(2, plan().trapNumber());

        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, false);
        assertEquals(1, plan().trapNumber());
    }

    @Test
    void aLockFromBeforeTheChoiceWasTurnedOnStillCounts() {
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, "SELECTED");
        clock.now = TRAP_1.plusSeconds(60);
        BearTrapChoices.lock(account, 1, TRAP_1);

        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, "AUTO");
        clock.now = TRAP_1.plus(Duration.ofHours(1));
        assertEquals(local(TRAP_1.plus(Duration.ofHours(48)).minus(Duration.ofMinutes(18))), plan().nextRun());
    }

    private void restart() {
        BearTrapTurns.useForTest(clock, () -> List.of(account), candidate -> true);
    }

    private BearTrapParticipationSchedule.Plan plan() {
        return BearTrapParticipationSchedule.resolve(account, clock, ZoneOffset.UTC).orElseThrow();
    }

    private static LocalDateTime local(Instant at) {
        return LocalDateTime.ofInstant(at, ZoneOffset.UTC);
    }

    private static final class MovableClock extends Clock {
        private Instant now;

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
