package dev.frostguard.tasks.combat.arrows;

import dev.frostguard.tasks.combat.arrows.TrapArrowScreen.Enhancement;

/** Gives the account's arrows to the traps with room, one trap after the other. */
final class TrapArrowVisit {

    static final int TRAPS = 2;
    /** One round gives all the slider offers, so a visit that needs more rounds is not doing what it should. */
    static final int MAX_ROUNDS = 10;

    /** The screen did not show what a step expected. */
    static final class UnexpectedScreenException extends RuntimeException {

        private static final long serialVersionUID = 1L;

        UnexpectedScreenException(String message) {
            super(message);
        }
    }

    /** Every method can throw {@link UnexpectedScreenException}. */
    interface Host {

        Enhancement select(int trap);

        /** Gives as many arrows as the game lets it and returns the window after it changed. */
        Enhancement contribute(Enhancement before);
    }

    /**
     * @param given   arrows that are gone from the account
     * @param left    arrows it still has, -1 when unknown
     * @param problem {@code null} when the arrows are used up, both traps are full or the round limit was reached
     */
    record Result(int given, int left, String problem) {
    }

    private TrapArrowVisit() {
    }

    static Result run(Host host, int firstTrap) {
        int given = 0;
        int left = -1;
        try {
            int rounds = 0;
            for (int trap : new int[] {firstTrap, TRAPS + 1 - firstTrap}) {
                Enhancement window = host.select(trap);
                left = window.arrows();
                while (!window.full() && window.arrows() > 0 && rounds < MAX_ROUNDS) {
                    Enhancement after = host.contribute(window);
                    rounds++;
                    given += window.arrows() - after.arrows();
                    window = after;
                    left = window.arrows();
                }
                if (left == 0 || rounds == MAX_ROUNDS) {
                    break;
                }
            }
            return new Result(given, left, null);
        } catch (UnexpectedScreenException exception) {
            return new Result(given, left, exception.getMessage());
        }
    }
}
