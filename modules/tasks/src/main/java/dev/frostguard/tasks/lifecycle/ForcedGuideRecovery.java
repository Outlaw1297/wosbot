package dev.frostguard.tasks.lifecycle;

import java.util.Optional;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.GuideHand;

/**
 * Follows a forced in-game guide until the home screen accepts input again.
 *
 * <p>A forced guide leaves the home screen visible but swallows every tap except the one under the
 * pointing hand. The caller has to establish that first, because the same hand also marks quests
 * that block nothing.
 */
final class ForcedGuideRecovery {

    /** The furnace 16 guide on Chief Profile took five taps; no guide seen so far needed more. */
    static final int MAX_TAPS = 12;
    static final int MAX_BACKS = 3;
    /** Pages opened by a tap need a moment before the next hand appears. */
    static final int QUIET_POLLS = 3;
    /** A tap that never moves the hand on is not the way through. */
    static final int MAX_SAME_TARGET_TAPS = 3;
    private static final int SAME_TARGET_DISTANCE = 45;

    enum Outcome {
        NO_GUIDE,
        /** The hand is gone and home is visible; only a new avatar tap proves that input works. */
        HOME_WITHOUT_HAND,
        /** The hand asks for gems or money. */
        PAID_STEP,
        STUCK
    }

    interface Screen {
        RawImageData capture();

        boolean homeVisible();

        /** Skips or taps through a story scene. Returns whether there was one. */
        boolean advanceScene();

        void tap(GuideHand hand, RawImageData frame);

        void back();

        void settle();
    }

    record Result(Outcome outcome, int taps, int backs) {
    }

    private ForcedGuideRecovery() {
    }

    static Result run(Screen screen) {
        int taps = 0;
        int backs = 0;
        int quiet = 0;
        int sameTarget = 0;
        AreaData previous = null;
        while (true) {
            RawImageData frame = screen.capture();
            Optional<GuideHand> hand = GuideHand.find(frame);
            if (hand.isPresent()) {
                quiet = 0;
                if (hand.get().paid()) {
                    return new Result(Outcome.PAID_STEP, taps, backs);
                }
                sameTarget = isSameTarget(previous, hand.get().target()) ? sameTarget + 1 : 1;
                previous = hand.get().target();
                if (taps == MAX_TAPS || sameTarget > MAX_SAME_TARGET_TAPS) {
                    return new Result(Outcome.STUCK, taps, backs);
                }
                screen.tap(hand.get(), frame);
                taps++;
                screen.settle();
                continue;
            }
            if (taps > 0 && screen.advanceScene()) {
                quiet = 0;
                screen.settle();
                continue;
            }
            if (++quiet < QUIET_POLLS) {
                screen.settle();
                continue;
            }
            if (taps == 0) {
                return new Result(Outcome.NO_GUIDE, taps, backs);
            }
            if (screen.homeVisible()) {
                return new Result(Outcome.HOME_WITHOUT_HAND, taps, backs);
            }
            if (backs == MAX_BACKS) {
                return new Result(Outcome.STUCK, taps, backs);
            }
            screen.back();
            backs++;
            quiet = 0;
            screen.settle();
        }
    }

    private static boolean isSameTarget(AreaData previous, AreaData current) {
        return previous != null
                && Math.abs(previous.topLeft().getX() - current.topLeft().getX()) <= SAME_TARGET_DISTANCE
                && Math.abs(previous.topLeft().getY() - current.topLeft().getY()) <= SAME_TARGET_DISTANCE;
    }
}
