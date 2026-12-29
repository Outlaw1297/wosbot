package dev.frostguard.tasks.lifecycle;

/**
 * Signs in to the configured character and checks the result before any task may run.
 *
 * <p>The character list only shows names. A login can hold two characters with the same name
 * in the same state, so a switch counts only after Chief Profile shows the configured ID.</p>
 */
final class CharacterSignIn {

    enum Check { MATCH, MISMATCH, UNREADABLE, HOME_NOT_READY }

    enum Switch { CONFIRMED, NEEDS_CHECK, NOT_FOUND, HOME_NOT_READY }

    enum Outcome { CONFIRMED, NOT_FOUND, UNREADABLE, HOME_NOT_READY }

    interface Steps {
        Check check();

        Switch switchCharacter();
    }

    private CharacterSignIn() {
    }

    static Outcome run(Steps steps, int maxSwitches) {
        for (int switches = 0; ; switches++) {
            switch (steps.check()) {
                case MATCH -> {
                    return Outcome.CONFIRMED;
                }
                case UNREADABLE -> {
                    return Outcome.UNREADABLE;
                }
                case HOME_NOT_READY -> {
                    return Outcome.HOME_NOT_READY;
                }
                case MISMATCH -> {
                    if (switches >= maxSwitches) {
                        return Outcome.NOT_FOUND;
                    }
                }
            }
            switch (steps.switchCharacter()) {
                case CONFIRMED -> {
                    return Outcome.CONFIRMED;
                }
                case NOT_FOUND -> {
                    return Outcome.NOT_FOUND;
                }
                case HOME_NOT_READY -> {
                    return Outcome.HOME_NOT_READY;
                }
                case NEEDS_CHECK -> {
                    // The next check reads the ID of the character that was just signed in.
                }
            }
        }
    }
}
