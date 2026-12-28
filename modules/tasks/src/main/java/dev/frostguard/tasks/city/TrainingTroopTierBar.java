package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.PointData;

/**
 * Horizontal troop-tier card bar on the training screen (y≈773).
 * Lower tiers sit on the left; higher tiers on the right.
 */
final class TrainingTroopTierBar {

    static final int RESET_DURATION_MS = 800;
    static final int RESET_SWIPES = 2;

    private static final PointData LEFT = new PointData(120, 773);
    private static final PointData RIGHT = new PointData(640, 773);

    /*
     * One page step drags a single card pitch over 800 ms, about 0.17 px/ms, so the bar follows the finger
     * without a fling and the five-card viewport keeps four cards in common with the previous page. Testers
     * reported the tier-bar swipes as too strong (December 2026): the reset drag travels about four pitches,
     * and reusing it for each step slid the bar past T9/T10 and settled on T5.
     */
    static final int PAGE_STEP_DURATION_MS = 800;
    private static final PointData PAGE_STEP_START = new PointData(250, 773);
    private static final PointData PAGE_STEP_END =
            new PointData(250 + TrainingTierBarReader.CARD_PITCH_PX, 773);

    private TrainingTroopTierBar() {
    }

    static PointData pageTowardHigherFrom() {
        return PAGE_STEP_END;
    }

    static PointData pageTowardHigherTo() {
        return PAGE_STEP_START;
    }

    static PointData pageTowardLowerFrom() {
        return PAGE_STEP_START;
    }

    static PointData pageTowardLowerTo() {
        return PAGE_STEP_END;
    }

    static PointData towardLowerFrom() {
        return LEFT;
    }

    static PointData towardLowerTo() {
        return RIGHT;
    }

    static PointData towardHigherFrom() {
        return RIGHT;
    }

    static PointData towardHigherTo() {
        return LEFT;
    }
}
