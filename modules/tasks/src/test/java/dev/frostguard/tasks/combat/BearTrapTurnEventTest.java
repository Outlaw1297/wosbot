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
import java.util.Optional;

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
    private static final int FIRST_MARCH = 18;
    private static final int SECOND_MARCH = 22;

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

    /** On 2026-12-30 such an account called two rallies in the whole trap. */
    @Test
    void anAccountAloneOnItsEmulatorCallsUntilTheTrapEnds() {
        BearTrapTurns.useForTest(clock, () -> List.of(first), account -> true);

        playEvent(0);

        assertEquals(1, turns.get(2L));
        assertTrue(rallies.get(2L) >= 4, () -> "rallies " + rallies);
    }

    @Test
    void failedCallsPauseTheNextOneButNeverEndThem() {
        RallyAttempts attempts = new RallyAttempts();
        attempts.record(false, Duration.ofSeconds(10));
        assertTrue(attempts.allowed(Duration.ofSeconds(11)));
        attempts.record(false, Duration.ofSeconds(20));
        assertFalse(attempts.allowed(Duration.ofSeconds(21)));
        assertFalse(attempts.allowed(Duration.ofSeconds(109)));
        assertTrue(attempts.allowed(Duration.ofSeconds(110)));

        attempts.record(false, Duration.ofSeconds(115));
        assertTrue(attempts.allowed(Duration.ofSeconds(116)), "a second try after the pause as well");
        attempts.record(false, Duration.ofSeconds(125));
        assertFalse(attempts.allowed(Duration.ofSeconds(126)));

        attempts.record(true, Duration.ofSeconds(220));
        assertTrue(attempts.allowed(Duration.ofSeconds(221)));
    }

    @Test
    void handsOverOnlyWhenTheNextAccountCanStillUseTheTime() {
        Duration early = Duration.ofSeconds(20);
        Duration plenty = Duration.ofMinutes(10);
        assertTrue(BearTrapTurnPolicy.handOver(true, early, plenty, false, Optional.empty(), JoinResult.NO_FREE_MARCH, 0));
        assertTrue(BearTrapTurnPolicy.handOver(true, early, plenty, false, Optional.empty(), JoinResult.NOTHING_OPEN, 2));
        assertTrue(BearTrapTurnPolicy.handOver(
                true, BearTrapTurnPolicy.FULL_TURN, plenty, true, Optional.empty(), JoinResult.JOINED, 0));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, false, Optional.empty(), JoinResult.NOTHING_OPEN, 1));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, true, Optional.empty(), JoinResult.NO_FREE_MARCH, 0));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, false, Optional.empty(), JoinResult.JOINED, 0));
        assertFalse(BearTrapTurnPolicy.handOver(false, plenty, plenty, false, Optional.empty(), JoinResult.NO_FREE_MARCH, 5));
        assertFalse(BearTrapTurnPolicy.handOver(
                true, plenty, Duration.ofSeconds(89), false, Optional.empty(), JoinResult.NO_FREE_MARCH, 5));
    }

    /**
     * The trap of 2026-12-28, where only these two accounts called rallies. Step times come from its
     * log; that run called four each, 6:15 to 6:36 apart.
     */
    @Test
    void callsTheNextRallyWhenTheLastOneIsHome() {
        Map<Long, List<Instant>> calls = playWithOnlyEachOther();

        List<Instant> firstCalls = calls.get(2L);
        List<Instant> secondCalls = calls.get(3L);
        assertEquals(5, firstCalls.size(), () -> "first " + firstCalls);
        assertEquals(4, secondCalls.size(), () -> "second " + secondCalls);
        for (List<Instant> own : calls.values()) {
            for (int i = 1; i < own.size(); i++) {
                long gap = Duration.between(own.get(i - 1), own.get(i)).toSeconds();
                assertTrue(gap <= 370, () -> "gap " + gap + " in " + own);
            }
        }
        assertFalse(firstCalls.get(4).plusSeconds(300 + FIRST_MARCH).isAfter(end), "the fifth still hits");
        assertTrue(joins.get(2L) >= 4, () -> "joins " + joins);
        assertTrue(joins.get(3L) >= 4, () -> "joins " + joins);
    }

    @Test
    void waitsForItsOwnRallyOnlyWhenLeavingWouldBringItBackTooLate() {
        Duration early = Duration.ofSeconds(10);
        Duration plenty = Duration.ofMinutes(15);
        Optional<Duration> laterPeer = Optional.of(Duration.ofSeconds(200));
        Optional<Duration> duePeer = Optional.of(Duration.ZERO);

        assertTrue(BearTrapTurnPolicy.waitForOwnRally(Duration.ofSeconds(80), laterPeer, early, plenty));
        assertTrue(BearTrapTurnPolicy.waitForOwnRally(Duration.ofSeconds(80), Optional.empty(), early, plenty));
        assertTrue(BearTrapTurnPolicy.waitForOwnRally(Duration.ofSeconds(30), duePeer, early, plenty));
        assertFalse(BearTrapTurnPolicy.waitForOwnRally(Duration.ofSeconds(80), duePeer, early, plenty),
                "the other account can call first");
        assertFalse(BearTrapTurnPolicy.waitForOwnRally(Duration.ofSeconds(120), laterPeer, early, plenty),
                "there is time to switch there and back");
        assertFalse(BearTrapTurnPolicy.waitForOwnRally(Duration.ZERO, laterPeer, early, plenty));
        assertFalse(BearTrapTurnPolicy.waitForOwnRally(
                Duration.ofSeconds(80), laterPeer, Duration.ofSeconds(90), plenty), "the turn would run out");
        assertFalse(BearTrapTurnPolicy.waitForOwnRally(
                Duration.ofSeconds(80), laterPeer, early, Duration.ofSeconds(400)), "no later call reaches the trap");
    }

    @Test
    void leavesAfterOneEmptyCheckWhenTheOtherAccountCanCall() {
        Duration early = Duration.ofSeconds(10);
        Duration plenty = Duration.ofMinutes(15);
        Optional<Duration> due = Optional.of(Duration.ofSeconds(20));
        assertTrue(BearTrapTurnPolicy.handOver(true, early, plenty, false, due, JoinResult.NOTHING_OPEN, 1));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, plenty, false, due, JoinResult.JOINED, 0));
        assertFalse(BearTrapTurnPolicy.handOver(
                true, early, plenty, false, Optional.of(Duration.ofSeconds(60)), JoinResult.NOTHING_OPEN, 1));
        assertFalse(BearTrapTurnPolicy.handOver(true, early, Duration.ofSeconds(380), false, due,
                JoinResult.NOTHING_OPEN, 1), "too late for the other account to call");
    }

    private Map<Long, List<Instant>> playWithOnlyEachOther() {
        Map<Long, List<Instant>> calls = new HashMap<>(Map.of(2L, new ArrayList<>(), 3L, new ArrayList<>()));
        Map<Long, Instant> lastJoined = new HashMap<>();
        for (AccountDescriptor account : List.of(second, first)) {
            BearTrapTurns.prepared(account);
        }
        clock.pass(Duration.between(clock.instant(), activation).toSeconds());
        signedIn = first.getId();
        boolean atTrap = true;
        while (clock.instant().isBefore(end)) {
            AccountDescriptor account = BearTrapTurns.holdsTurn(first) ? first : second;
            assertTrue(BearTrapTurns.holdsTurn(account));
            if (!account.getId().equals(signedIn)) {
                clock.pass(42);
                signedIn = account.getId();
            }
            BearTrapTurns.begin(account);
            Instant started = clock.instant();
            int empty = 0;
            while (clock.instant().isBefore(end)) {
                assertTrue(BearTrapTurns.holdsTurn(account), "a wait must not outlast the turn limit");
                if (BearTrapTurnPolicy.approachTrap(BearTrapTurns.untilOwnRallyBack(account), untilEnd())) {
                    clock.pass(atTrap ? 0 : 14);
                    atTrap = true;
                    clock.pass(BearTrapTurns.untilOwnRallyBack(account).toSeconds());
                }
                if (BearTrapTurnPolicy.canCallAfter(Duration.ZERO, untilEnd())
                        && !BearTrapTurns.ownRallyOut(account)) {
                    clock.pass(atTrap ? 7 : 21);
                    long march = account == first ? FIRST_MARCH : SECOND_MARCH;
                    BearTrapTurns.rallyOut(account, BearTrapTurnPolicy.rallySeconds(march));
                    calls.get(account.getId()).add(clock.instant());
                }
                atTrap = false;
                List<Instant> others = calls.get(account == first ? 3L : 2L);
                Instant open = others.isEmpty() ? null : others.get(others.size() - 1);
                JoinResult join = open != null && clock.instant().isBefore(open.plusSeconds(290))
                        && !open.equals(lastJoined.put(account.getId(), open))
                        ? JoinResult.JOINED : JoinResult.NOTHING_OPEN;
                clock.pass(join == JoinResult.JOINED ? 11 : 5);
                empty = join == JoinResult.JOINED ? 0 : empty + 1;
                if (join == JoinResult.JOINED) {
                    joins.merge(account.getId(), 1, Integer::sum);
                }
                Duration onTurn = Duration.between(started, clock.instant());
                Optional<Duration> peer = BearTrapTurns.untilPeerCanCall(account);
                if (!BearTrapTurnPolicy.waitForOwnRally(
                        BearTrapTurns.untilOwnRallyBack(account), peer, onTurn, untilEnd())
                        && BearTrapTurnPolicy.handOver(BearTrapTurns.peerReady(account), onTurn, untilEnd(),
                                false, peer, join, empty)) {
                    BearTrapTurns.finish(account);
                    break;
                }
                clock.pass(1);
            }
        }
        return calls;
    }

    private Duration untilEnd() {
        return Duration.between(clock.instant(), end);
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
        RallyAttempts attempts = new RallyAttempts();
        int empty = 0;
        while (clock.instant().isBefore(end)) {
            if (Duration.between(clock.instant(), end).toSeconds() > 360 && !BearTrapTurns.ownRallyOut(account)
                    && attempts.allowed(Duration.between(started, clock.instant())) && free(account) > 0) {
                clock.pass(CALL_SECONDS);
                attempts.record(true, Duration.between(started, clock.instant()));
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
                    false, BearTrapTurns.untilPeerCanCall(account), join, empty)) {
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
        account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_CALL_RALLY_BOOL, true);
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
