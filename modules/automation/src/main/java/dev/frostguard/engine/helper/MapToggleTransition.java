package dev.frostguard.engine.helper;

import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/**
 * Waits for the City/World toggle to finish. While the other map loads, neither anchor is
 * visible, and Back during that load raises the Quit game dialog.
 */
final class MapToggleTransition {

    static final long INITIAL_WAIT_MS = 2_000L;
    static final long POLL_MS = 1_000L;
    static final int EXTRA_POLLS = 6;

    private MapToggleTransition() {
    }

    static boolean await(BooleanSupplier arrived, BooleanSupplier stillOnOrigin, LongConsumer sleeper,
                         Runnable checkpoint) {
        sleeper.accept(INITIAL_WAIT_MS);
        if (arrived.getAsBoolean()) {
            return true;
        }
        for (int poll = 0; poll < EXTRA_POLLS; poll++) {
            checkpoint.run();
            if (stillOnOrigin.getAsBoolean()) {
                return false;
            }
            sleeper.accept(POLL_MS);
            if (arrived.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}
