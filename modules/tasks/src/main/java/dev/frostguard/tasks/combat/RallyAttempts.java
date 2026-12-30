package dev.frostguard.tasks.combat;

import java.time.Duration;

/**
 * Limits repeated failures to call an own rally within one turn. An account that shares its emulator
 * with no other bear account has a single turn for the whole trap, so a rally that went out must not
 * count, and failures must not end its calls for good.
 */
final class RallyAttempts {

    static final int MAX_FAILED = 2;
    static final Duration PAUSE_AFTER_FAILURES = BearTrapTurnPolicy.FULL_TURN;

    private int failed;
    private Duration lastFailure = Duration.ZERO;

    boolean allowed(Duration onTurn) {
        return failed < MAX_FAILED || onTurn.minus(lastFailure).compareTo(PAUSE_AFTER_FAILURES) >= 0;
    }

    void record(boolean called, Duration onTurn) {
        if (called) {
            failed = 0;
            return;
        }
        failed = failed >= MAX_FAILED ? 1 : failed + 1;
        lastFailure = onTurn;
    }
}
