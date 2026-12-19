package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.PointData;

/**
 * Horizontal troop-tier card bar on the training screen (y≈773).
 * Lower tiers sit on the left; higher tiers on the right.
 *
 * <p>The reset gesture is a long drag that parks the bar at one end. The probe
 * step is a short, slow drag toward lower tiers. Cards are 133-137 px apart on
 * the saved T6-T8 frame, so 120 px over 700 ms moves the bar by less than one
 * card without a fling. Reusing the reset drag for each probe miss slid the
 * bar about four cards per miss and settled on T5/T4 instead of T9/T10
 * (tester account logs from 14 December 2026).
 */
final class TrainingTroopTierBar {

    static final int RESET_DURATION_MS = 800;
    static final int RESET_SWIPES = 2;

    static final int PROBE_STEP_DURATION_MS = 700;
    /** Two steps move the bar by more than one card. */
    static final int PROBE_STEPS_PER_TIER = 2;
    /** Enough steps to cross the whole bar from its higher-tier end. */
    static final int PROBE_MAX_STEPS = 12;

    private static final PointData LEFT = new PointData(120, 773);
    private static final PointData RIGHT = new PointData(640, 773);
    private static final PointData PROBE_STEP_FROM = new PointData(300, 773);
    private static final PointData PROBE_STEP_TO = new PointData(420, 773);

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

    static PointData probeStepTowardLowerFrom() {
        return PROBE_STEP_FROM;
    }

    static PointData probeStepTowardLowerTo() {
        return PROBE_STEP_TO;
    }
}
