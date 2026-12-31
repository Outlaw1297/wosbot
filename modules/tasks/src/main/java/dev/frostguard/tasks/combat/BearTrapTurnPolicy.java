package dev.frostguard.tasks.combat;

import java.time.Duration;
import java.util.Optional;

/** Decides when an account has done what it can and should hand the emulator to the next one. */
final class BearTrapTurnPolicy {

    enum JoinResult {
        JOINED,
        NOTHING_OPEN,
        NO_FREE_MARCH,
        NOT_JOINING
    }

    /** Long enough for one own rally and several joins, short enough to be back when a rally returns. */
    static final Duration FULL_TURN = Duration.ofSeconds(90);
    /** A switch takes about 40 seconds, so a later one leaves the next account nothing to do. */
    static final Duration LAST_SWITCH_BEFORE_END = Duration.ofSeconds(90);
    /** Starting another emulator and signing in took about 90 seconds on 2026-12-30, longer behind other starts. */
    static final Duration LAST_COLD_START_BEFORE_END = Duration.ofSeconds(180);
    /** Handing over, a short visit of the other account, and coming back took 100 to 110 seconds live. */
    static final Duration ROUND_TRIP = Duration.ofSeconds(110);
    /** From the end of one turn until the next account can act. */
    static final Duration SWITCH = Duration.ofSeconds(45);
    /** Waiting for a rally must leave time to call the next one before the turn is taken away. */
    static final Duration LONGEST_WAIT_UNTIL = Duration.ofSeconds(150);
    /** Moving the camera to the trap took 14 seconds live. */
    static final Duration APPROACH = Duration.ofSeconds(18);
    /** Up to 20 seconds to call, 5 minutes to gather, and a march of about 20 seconds. */
    static final Duration LAST_CALL_BEFORE_END = Duration.ofSeconds(345);
    /** Operator, 2026-12-30. */
    static final Duration PET_SKILLS_LAST = Duration.ofHours(1);
    static final int EMPTY_CHECKS = 2;
    /** Six recalls took about 25 seconds; this only bounds a recall that does not take effect. */
    static final int MAX_RECALLS_WITHOUT_WAITING = 12;
    static final Duration WAIT_STEP = Duration.ofSeconds(10);

    private BearTrapTurnPolicy() {
    }

    /** Whether pet skills activated now still cover the end of the trap. */
    static boolean petsCoverTrap(Duration untilEnd) {
        return untilEnd.compareTo(PET_SKILLS_LAST) <= 0;
    }

    /**
     * While both traps are open, the first join could lock the account to the other one. Its own
     * rally is certain to target the right trap. An account that calls none can only join.
     */
    static boolean holdJoins(boolean otherTrapOpen, boolean locked, boolean callsOwnRally) {
        return otherTrapOpen && !locked && callsOwnRally;
    }

    /** Whether a rally called after the given wait still reaches the trap. */
    static boolean canCallAfter(Duration wait, Duration untilEnd) {
        return untilEnd.minus(wait).compareTo(LAST_CALL_BEFORE_END) > 0;
    }

    /** Whether to go to the trap now, so that the next rally starts the moment the last one is home. */
    static boolean approachTrap(Duration untilOwnRallyBack, Duration untilEnd) {
        return !untilOwnRallyBack.isZero() && untilOwnRallyBack.compareTo(APPROACH) <= 0
                && canCallAfter(untilOwnRallyBack, untilEnd);
    }

    /**
     * Whether to stay for the own rally instead of handing over. Leaving would bring the account back
     * too late, unless another account can call before that and is reached in time.
     */
    static boolean waitForOwnRally(Duration untilOwnRallyBack, Optional<Duration> untilPeerCanCall,
            Duration onTurn, Duration untilEnd) {
        if (untilOwnRallyBack.isZero() || untilOwnRallyBack.compareTo(ROUND_TRIP) > 0
                || onTurn.plus(untilOwnRallyBack).compareTo(LONGEST_WAIT_UNTIL) > 0
                || !canCallAfter(untilOwnRallyBack, untilEnd)) {
            return false;
        }
        return untilOwnRallyBack.compareTo(SWITCH) <= 0
                || untilPeerCanCall.map(peer -> untilOwnRallyBack.compareTo(peer) <= 0).orElse(true);
    }

    /** @param untilPeerCanCall when another account can call a rally, or empty when none does */
    static boolean handOver(boolean peerReady, Duration onTurn, Duration untilEnd, boolean rallyPending,
            Optional<Duration> untilPeerCanCall, JoinResult lastJoin, int emptyChecks) {
        if (!peerReady || untilEnd.compareTo(LAST_SWITCH_BEFORE_END) < 0) {
            return false;
        }
        if (onTurn.compareTo(FULL_TURN) >= 0) {
            return true;
        }
        if (rallyPending) {
            return false;
        }
        return lastJoin == JoinResult.NO_FREE_MARCH || lastJoin == JoinResult.NOT_JOINING
                || emptyChecks >= (peerCallIsDue(untilPeerCanCall, untilEnd) ? 1 : EMPTY_CHECKS);
    }

    /**
     * Across emulators an account does not stay for its own rally: the next account has usually
     * played less, and the rotation brings this one back when its rally is home.
     */
    static boolean handOverSlot(boolean peerReady, boolean coldStart, Duration onTurn, Duration untilEnd,
            boolean rallyPending, Optional<Duration> untilPeerCanCall, JoinResult lastJoin, int emptyChecks) {
        if (coldStart && untilEnd.compareTo(LAST_COLD_START_BEFORE_END) < 0) {
            return false;
        }
        return handOver(peerReady, onTurn, untilEnd, rallyPending, untilPeerCanCall, lastJoin, emptyChecks);
    }

    private static boolean peerCallIsDue(Optional<Duration> untilPeerCanCall, Duration untilEnd) {
        return untilPeerCanCall.filter(wait -> wait.compareTo(SWITCH) <= 0).isPresent()
                && canCallAfter(SWITCH, untilEnd);
    }

    /** Gathering time, the way there and back, and a small margin for the fight itself. */
    static long rallySeconds(long marchSeconds) {
        return 5 * 60 + 2 * marchSeconds + 5;
    }
}
