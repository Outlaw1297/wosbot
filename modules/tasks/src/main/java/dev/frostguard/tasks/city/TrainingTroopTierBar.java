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
     * One page step drags two card pitches so the five-card viewport keeps three cards in common with the
     * previous page. The reset swipe travels about four pitches and can skip tiers between probes.
     */
    static final int PAGE_STEP_DURATION_MS = 800;
    private static final PointData PAGE_STEP_START = new PointData(200, 773);
    private static final PointData PAGE_STEP_END =
            new PointData(200 + 2 * TrainingTierBarReader.CARD_PITCH_PX, 773);

    private TrainingTroopTierBar() {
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
