package dev.frostguard.tasks.combat;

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
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.BearTrapTurns;
import dev.frostguard.tasks.combat.BearTrapTurnPolicy.JoinResult;

/**
 * The trap of 2026-12-30: 14 accounts on 14 emulators and 4 slots. Step times come from that log,
 * where emulators started one after another in about 80 seconds each.
 */
@Timeout(30)
class BearTrapSharedSlotsEventTest {

    private static final int BOOT_SECONDS = 80;
    private static final int SIGN_IN_SECONDS = 10;
    private static final int PREPARE_SECONDS = 50;
    private static final int CALL_SECONDS = 25;
    private static final int JOIN_SECONDS = 10;
    private static final int EMPTY_SECONDS = 8;

    private final Instant activation = Instant.parse("2026-12-30T19:00:00Z");
    private final Instant end = activation.plusSeconds(1800);
    private final SimulatedClock clock = new SimulatedClock(activation.minusSeconds(3600));
    private final List<Player> players = new ArrayList<>();
    private final List<Instant> openRallies = new ArrayList<>();
    private Instant bootFree = Instant.MIN;
    private int slots;

    @AfterEach
    void close() {
        BearTrapTurns.reset();
    }

    @Test
    void allFourteenAccountsPrepareInTimeAndCallARally() {
        playTrap(14, 4, 28);
        assertEveryonePlayed();
    }

    @Test
    void followsTheNumberOfEmulatorsThatMayRun() {
        playTrap(14, 5, 28);
        assertEveryonePlayed();
    }

    @Test
    void worksWithTwoSlotsAndPetsStillCoverTheTrap() {
        playTrap(14, 2, 28);
        assertEveryonePlayed();
    }

    @Test
    void worksWithOneSlotAndDefersEarlyPets() {
        playTrap(12, 1, 41);
        assertTrue(players.stream().anyMatch(player -> player.deferredPets));
        assertTrue(players.stream().filter(player -> player.rallies > 0).count() >= 8, summary());
        assertFair();
    }

    @Test
    void petsWaitUntilTheyCoverTheWholeTrap() {
        assertTrue(BearTrapTurnPolicy.petsCoverTrap(Duration.ofMinutes(60)));
        assertTrue(BearTrapTurnPolicy.petsCoverTrap(Duration.ofMinutes(10)));
        assertFalse(BearTrapTurnPolicy.petsCoverTrap(Duration.ofMinutes(60).plusSeconds(1)));
    }

    @Test
    void holdsJoinsOnlyUntilTheOwnRallyLocksAnOverlappingTrap() {
        assertTrue(BearTrapTurnPolicy.holdJoins(true, false, true));
        assertFalse(BearTrapTurnPolicy.holdJoins(true, true, true));
        assertFalse(BearTrapTurnPolicy.holdJoins(false, false, true));
        assertFalse(BearTrapTurnPolicy.holdJoins(true, false, false));
    }

    private void playTrap(int accounts, int limit, int leadMinutes) {
        slots = limit;
        for (long id = 1; id <= accounts; id++) {
            players.add(new Player(account(id)));
        }
        BearTrapTurns.useForTest(clock, () -> players.stream().map(player -> player.account).toList(),
                account -> true,
                account -> players.stream().anyMatch(player -> player.account == account && player.hasSlot),
                slots);
        clock.now = activation.minusSeconds(leadMinutes * 60 + 1);
        assertTrue(BearTrapTurns.window(players.get(0).account).isEmpty());
        clock.now = activation.minusSeconds(leadMinutes * 60);
        assertTrue(BearTrapParticipationSchedule.shouldClaimEmulatorNow(players.get(0).account));

        while (clock.now.isBefore(end)) {
            for (Player player : players) {
                player.step();
            }
            assertTrue(players.stream().filter(player -> player.hasSlot).count() <= slots);
            if (clock.now.equals(activation)) {
                for (Player player : players) {
                    assertTrue(BearTrapTurns.isPrepared(player.account), player.account.getName() + " is prepared");
                }
            }
            clock.now = clock.now.plusSeconds(1);
        }

    }

    private String summary() {
        return players.stream().map(player -> player.visits + "/" + player.rallies).toList().toString();
    }

    private void assertEveryonePlayed() {
        for (Player player : players) {
            assertTrue(player.rallies >= 1, summary());
            assertTrue(player.visits >= 1, summary());
        }
        assertFair();
    }

    private void assertFair() {
        String summary = summary();
        int most = players.stream().mapToInt(player -> player.visits).max().orElseThrow();
        int least = players.stream().mapToInt(player -> player.visits).min().orElseThrow();
        assertTrue(most - least <= 1, summary);
    }

    @Test
    void leavesEarlierForAColdStartThanForACharacterSwitch() {
        Duration onTurn = Duration.ofSeconds(30);
        Duration late = Duration.ofSeconds(150);
        assertFalse(BearTrapTurnPolicy.handOverSlot(true, true, onTurn, late, false, Optional.empty(),
                JoinResult.NO_FREE_MARCH, 0));
        assertTrue(BearTrapTurnPolicy.handOverSlot(true, false, onTurn, late, false, Optional.empty(),
                JoinResult.NO_FREE_MARCH, 0));
        assertTrue(BearTrapTurnPolicy.handOverSlot(true, true, onTurn, Duration.ofMinutes(10), false,
                Optional.empty(), JoinResult.NO_FREE_MARCH, 0));
        assertFalse(BearTrapTurnPolicy.handOverSlot(false, true, onTurn, Duration.ofMinutes(10), false,
                Optional.empty(), JoinResult.NO_FREE_MARCH, 0));
    }

    private enum Phase { AWAY, STARTING, PREPARING, WAITING, PLAYING }

    private final class Player {
        final AccountDescriptor account;
        final List<Instant> joined = new ArrayList<>();
        Phase phase = Phase.AWAY;
        boolean hasSlot;
        boolean deferredPets;
        Instant busyUntil;
        Instant turnStart;
        JoinResult last;
        int empty;
        int visits;
        int rallies;

        Player(AccountDescriptor account) {
            this.account = account;
        }

        void step() {
            boolean mine = BearTrapTurns.holdsTurn(account);
            if (phase == Phase.AWAY) {
                if (mine) {
                    hasSlot = true;
                    Instant boot = bootFree.isAfter(clock.now) ? bootFree : clock.now;
                    bootFree = boot.plusSeconds(BOOT_SECONDS);
                    busyUntil = bootFree.plusSeconds(SIGN_IN_SECONDS);
                    phase = Phase.STARTING;
                }
                return;
            }
            assertTrue(mine, "a healthy visit keeps its turn: " + account.getName() + " " + phase);
            if (clock.now.isBefore(busyUntil)) {
                return;
            }
            switch (phase) {
                case STARTING -> {
                    BearTrapTurns.begin(account);
                    if (BearTrapTurns.isPrepared(account)) {
                        phase = Phase.WAITING;
                    } else {
                        phase = Phase.PREPARING;
                        busyUntil = clock.now.plusSeconds(PREPARE_SECONDS);
                    }
                }
                case PREPARING -> {
                    deferredPets = !BearTrapTurnPolicy.petsCoverTrap(untilEnd());
                    BearTrapTurns.petsPending(account, deferredPets);
                    BearTrapTurns.prepared(account);
                    phase = Phase.WAITING;
                }
                case WAITING -> {
                    if (clock.now.isBefore(activation)) {
                        if (BearTrapTurns.peerNeedsPreparation(account)) {
                            leave();
                        }
                    } else {
                        assertTrue(BearTrapTurnPolicy.petsCoverTrap(untilEnd()));
                        BearTrapTurns.petsPending(account, false);
                        phase = Phase.PLAYING;
                        turnStart = clock.now;
                        visits++;
                        empty = 0;
                        last = null;
                        if (!BearTrapTurns.ownRallyOut(account)
                                && BearTrapTurnPolicy.canCallAfter(Duration.ZERO, untilEnd())) {
                            rallies++;
                            BearTrapTurns.rallyOut(account, BearTrapTurnPolicy.rallySeconds(20));
                            openRallies.add(clock.now);
                            busyUntil = clock.now.plusSeconds(CALL_SECONDS);
                        }
                    }
                }
                case PLAYING -> play();
                default -> throw new IllegalStateException();
            }
        }

        private void play() {
            if (last != null && BearTrapTurnPolicy.handOverSlot(BearTrapTurns.peerReady(account),
                    BearTrapTurns.nextIsOnAnotherEmulator(account), Duration.between(turnStart, clock.now),
                    untilEnd(), false, BearTrapTurns.untilPeerCanCall(account), last, empty)) {
                leave();
                return;
            }
            joined.removeIf(back -> !back.isAfter(clock.now));
            Optional<Instant> open = openRallies.stream()
                    .filter(called -> clock.now.isBefore(called.plusSeconds(280)))
                    .filter(called -> !joined.contains(called.plusSeconds(320)))
                    .findFirst();
            if (joined.size() >= 5) {
                last = JoinResult.NO_FREE_MARCH;
            } else if (open.isPresent()) {
                joined.add(open.get().plusSeconds(320));
                last = JoinResult.JOINED;
            } else {
                last = JoinResult.NOTHING_OPEN;
            }
            empty = last == JoinResult.NOTHING_OPEN ? empty + 1 : 0;
            busyUntil = clock.now.plusSeconds(last == JoinResult.JOINED ? JOIN_SECONDS : EMPTY_SECONDS);
        }

        private void leave() {
            BearTrapTurns.finish(account);
            if (BearTrapTurns.holdsTurn(account)) {
                phase = Phase.STARTING;
                return;
            }
            hasSlot = false;
            phase = Phase.AWAY;
        }
    }

    private Duration untilEnd() {
        return Duration.between(clock.now, end);
    }

    private AccountDescriptor account(long id) {
        AccountDescriptor account = new AccountDescriptor(id, "Account " + id, "emu" + id, true, 100 - id, 30L);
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
