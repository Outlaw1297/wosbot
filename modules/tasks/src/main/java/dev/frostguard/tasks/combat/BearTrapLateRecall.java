package dev.frostguard.tasks.combat;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

/**
 * Follows gather troops recalled after the trap opened. The own rally waits for them, so that it is
 * not called with whatever troops happened to be home. Joining goes on meanwhile.
 */
final class BearTrapLateRecall {

    /** @param recalled marches sent home by this look; @param allHome no march is left on the map */
    record Look(int recalled, boolean allHome) {
    }

    /** Recalled troops were home 75 to 105 seconds after the last recall on 2026-12-30. */
    static final Duration LONGEST_WAIT = Duration.ofMinutes(2);
    /** Each look expands the march panel and takes several seconds. */
    static final Duration CHECK_EVERY = Duration.ofSeconds(30);
    /** A march still on its way out can only be recalled once it has arrived. */
    static final int MAX_CHECKS = 5;

    private LocalDateTime holdUntil;
    private LocalDateTime nextCheck;
    private int checksLeft;

    void reset() {
        holdUntil = null;
        checksLeft = 0;
    }

    void started(Look look, LocalDateTime now) {
        reset();
        if (!look.allHome()) {
            checksLeft = MAX_CHECKS;
            note(look, now);
        }
    }

    /** Looks at the marches again when it is time. Returns true when it looked. */
    boolean follow(LocalDateTime now, Supplier<Look> look) {
        if (holdUntil != null && !now.isBefore(holdUntil)) {
            holdUntil = null;
        }
        if (checksLeft == 0 || now.isBefore(nextCheck)) {
            return false;
        }
        checksLeft--;
        Look seen = look.get();
        if (seen.allHome()) {
            reset();
        } else {
            note(seen, now);
        }
        return true;
    }

    private void note(Look look, LocalDateTime now) {
        nextCheck = now.plus(CHECK_EVERY);
        if (look.recalled() > 0 && holdUntil == null) {
            holdUntil = now.plus(LONGEST_WAIT);
        }
    }

    boolean holdsOwnRally() {
        return holdUntil != null;
    }

    /** While the own rally waits, the last free march is kept for it. */
    boolean mayJoin(boolean callsOwnRally, IntSupplier freeMarches) {
        return holdUntil == null || !callsOwnRally || freeMarches.getAsInt() > 1;
    }
}
