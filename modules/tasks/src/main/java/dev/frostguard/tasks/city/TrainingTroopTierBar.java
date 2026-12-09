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

    private TrainingTroopTierBar() {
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
