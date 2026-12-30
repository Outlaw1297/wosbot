package dev.frostguard.tasks.combat.squads;

import java.util.Optional;
import java.util.function.BiPredicate;
import java.util.function.Supplier;

/**
 * Pages through a list so that no entry is skipped. The game lets a list slide on after a swipe, and only entries that
 * are completely visible can be read, so a page counts only when it shares an entry with the page before.
 */
final class ListPages<P> {

    private static final int MAX_STEPS_BACK = 2;

    private final Supplier<P> forward;
    private final Supplier<P> stepBack;
    private final BiPredicate<P, P> unchanged;
    private final BiPredicate<P, P> overlap;

    /** @param stepBack moves back by a third of the way forward, so that the allowed steps never undo all of it */
    ListPages(Supplier<P> forward, Supplier<P> stepBack, BiPredicate<P, P> unchanged, BiPredicate<P, P> overlap) {
        this.forward = forward;
        this.stepBack = stepBack;
        this.unchanged = unchanged;
        this.overlap = overlap;
    }

    /** @return the page after the given one, or empty at the end of the list */
    Optional<P> after(P page) {
        P next = forward.get();
        if (unchanged.test(page, next)) {
            return Optional.empty();
        }
        for (int steps = 0; !overlap.test(page, next); steps++) {
            if (steps == MAX_STEPS_BACK) {
                throw new BearSquadVisit.UnexpectedScreenException("a list moved too far at once");
            }
            next = stepBack.get();
        }
        return Optional.of(next);
    }
}
