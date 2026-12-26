package dev.frostguard.tasks.combat;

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
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.BearTrapTurns;
import dev.frostguard.tasks.combat.BearTrapTurnPolicy.JoinResult;

/**
 * Plays a whole trap with the real turn order and turn policy. Only the game is simulated: switches
 * take the 40 seconds measured in December 2026, and each account has four marches.
 */
@Timeout(20)
class BearTrapTurnEventTest {

    private static final int SWITCH_SECONDS = 40;
    private static final int CALL_SECONDS = 25;
    private static final int JOIN_SECONDS = 10;
    private static final int MARCH_SECONDS = 30;
    private static final int MARCHES = 4;

    private final Instant activation = Instant.parse("2026-12-27T04:00:00Z");
    private final Instant end = activation.plusSeconds(1800);
    private final SimulatedClock clock = new SimulatedClock(activation.minusSeconds(600));
    private final AccountDescriptor first = account(2L, 50L);
    private final AccountDescriptor second = account(3L, 10L);
    private final Map<Long, List<Instant>> marchesBack = new HashMap<>();
    private final Map<Long, Integer> turns = new HashMap<>();
    private final Map<Long, Integer> rallies = new HashMap<>();
    private final Map<Long, Integer> joins = new HashMap<>();
    private Long signedIn;

    @BeforeEach
    void open() {
        BearTrapTurns.useForTest(clock, () -> List.of(first, second), account -> true);
    }

    @AfterEach
    void close() {
        BearTrapTurns.reset();
    }

    @Test
    void bothAccountsPrepareBeforeTheTrapAndKeepCallingAndJoiningUntilItEnds() {
        playEvent(0);

        for (AccountDescriptor account : List.of(first, second)) {
            assertTrue(turns.get(account.getId()) >= 6, () -> "turns " + turns);
            assertTrue(rallies.get(account.getId()) >= 3, () -> "rallies " + rallies);
            assertTrue(joins.get(account.getId()) >= 6, () -> "joins " + joins);
            assertTrue(BearTrapTurns.leave(account), "both accounts resume their other tasks afterwards");
        }
    }

    @Test
    void oneAccountKeepsPlayingWhenTheOtherCannotSignIn() {
        playEvent(3L);

        assertEquals(0, turns.getOrDefault(3L, 0));
        assertTrue(rallies.get(2L) >= 4, () -> "rallies " + rallies);
        assertTrue(BearTrapTurns.leave(first));
        assertFalse(BearTrapTurns.leave(second));
    }

    @Test
    void handsOverOnlyWhenTheNextAccountCanStillUseTheTime() {
        Duration early = Duration.ofSeconds(20);
        Duration plenty = Duration.ofMinutes(10);
        assertTrue(BearTrapTurnPolicy.handOver(true, early, plenty, false, JoinResult.NO_FREE_MARCH, 0));
        assertTrue(BearTrapTurnPolicy.handOver(true, early, plenty, false, JoinResult.NOTHING_OPEN, 2));
        assertTrue(BearTrapTurnPolicy.handOver(
                true, BearTrapTurnPolicy.FULL_TURN, plenty, true, JoinResult.JOINED, 0));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, false, JoinResult.NOTHING_OPEN, 1));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, true, JoinResult.NO_FREE_MARCH, 0));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, false, JoinResult.JOINED, 0));
        assertFalse(BearTrapTurnPolicy.handOver(false, plenty, plenty, false, JoinResult.NO_FREE_MARCH, 5));
        assertFalse(BearTrapTurnPolicy.handOver(
                true, plenty, Duration.ofSeconds(89), false, JoinResult.NO_FREE_MARCH, 5));
    }

    private void playEvent(long brokenAccount) {
        while (clock.instant().isBefore(end)) {
            AccountDescriptor account = BearTrapTurns.holdsTurn(first) ? first : second;
            assertTrue(BearTrapTurns.holdsTurn(account));
            if (account.getId() == brokenAccount) {
                clock.pass(1);
                continue;
            }
            if (!account.getId().equals(signedIn)) {
                clock.pass(SWITCH_SECONDS);
                signedIn = account.getId();
            }
            if (clock.instant().isBefore(end)) {
                visit(account);
            }
        }
    }

    private void visit(AccountDescriptor account) {
        BearTrapTurns.begin(account);
        if (!BearTrapTurns.isPrepared(account)) {
            clock.pass(60);
            BearTrapTurns.prepared(account);
        }
        if (clock.instant().isBefore(activation)) {
            if (BearTrapTurns.peerNeedsPreparation(account)) {
                BearTrapTurns.finish(account);
                return;
            }
            clock.pass(Duration.between(clock.instant(), activation).toSeconds());
        }
        turns.merge(account.getId(), 1, Integer::sum);
        Instant started = clock.instant();
        int empty = 0;
        while (clock.instant().isBefore(end)) {
            if (Duration.between(clock.instant(), end).toSeconds() > 360 && !BearTrapTurns.ownRallyOut(account)
                    && free(account) > 0) {
                clock.pass(CALL_SECONDS);
                long seconds = BearTrapTurnPolicy.rallySeconds(MARCH_SECONDS);
                BearTrapTurns.rallyOut(account, seconds);
                send(account, seconds);
                rallies.merge(account.getId(), 1, Integer::sum);
            }
            clock.pass(JOIN_SECONDS);
            JoinResult join = free(account) == 0 ? JoinResult.NO_FREE_MARCH : JoinResult.JOINED;
            if (join == JoinResult.JOINED) {
                send(account, 180);
                joins.merge(account.getId(), 1, Integer::sum);
            }
            if (BearTrapTurnPolicy.handOver(BearTrapTurns.peerReady(account),
                    Duration.between(started, clock.instant()), Duration.between(clock.instant(), end),
                    false, join, empty)) {
                BearTrapTurns.finish(account);
                return;
            }
        }
    }

    private void send(AccountDescriptor account, long seconds) {
        marchesBack.computeIfAbsent(account.getId(), ignored -> new ArrayList<>())
                .add(clock.instant().plusSeconds(seconds));
    }

    private int free(AccountDescriptor account) {
        List<Instant> out = marchesBack.computeIfAbsent(account.getId(), ignored -> new ArrayList<>());
        out.removeIf(back -> !back.isAfter(clock.instant()));
        return MARCHES - out.size();
    }

    private AccountDescriptor account(long id, long priority) {
        AccountDescriptor account = new AccountDescriptor(id, "Account " + id, "1", true, priority, 30L);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
                DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm")
                        .format(LocalDateTime.ofInstant(activation, ZoneOffset.UTC)));
        return account;
    }

    private static final class SimulatedClock extends Clock {
        private Instant now;

        private SimulatedClock(Instant now) {
            this.now = now;
        }

        private void pass(long seconds) {
            now = now.plusSeconds(seconds);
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
