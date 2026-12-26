package dev.frostguard.tasks.combat;

import java.time.Duration;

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
    static final int EMPTY_CHECKS = 2;
    static final int MAX_RALLY_ATTEMPTS = 2;

    private BearTrapTurnPolicy() {
    }

    static boolean handOver(boolean peerReady, Duration onTurn, Duration untilEnd, boolean rallyPending,
            JoinResult lastJoin, int emptyChecks) {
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
                || emptyChecks >= EMPTY_CHECKS;
    }

    /** Gathering time, the way there and back, and a small margin for the fight itself. */
    static long rallySeconds(long marchSeconds) {
        return 5 * 60 + 2 * marchSeconds + 5;
    }
}
