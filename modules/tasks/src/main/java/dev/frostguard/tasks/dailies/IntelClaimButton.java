package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.util.Optional;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.color.GameColors;

/**
 * Finds the green Claim All button. It sits on the right beside Execute All, or
 * is one wide button in the middle for accounts without Execute All.
 */
final class IntelClaimButton {

    private static final int MIN_GREEN_PIXELS = 800;

    private IntelClaimButton() {
    }

    /** Returns the fill area of the active button, or empty when nothing can be claimed. */
    static Optional<AreaData> activeFill(BufferedImage frame) {
        AreaData right = CommonGameAreas.INTEL_CLAIM_BUTTON_FILL;
        int green = green(frame, right);
        if (green >= MIN_GREEN_PIXELS
                && green > IntelligenceRoutine.countPixels(frame, right, GameColors::isIntelExecuteGrey)) {
            return Optional.of(right);
        }
        // This area also covers parts of both buttons of the other layout, so most of it must be green.
        AreaData wide = CommonGameAreas.INTEL_CLAIM_WIDE_BUTTON_FILL;
        return green(frame, wide) * 2 > pixels(wide) ? Optional.of(wide) : Optional.empty();
    }

    private static int green(BufferedImage frame, AreaData area) {
        return IntelligenceRoutine.countPixels(frame, area, GameColors::isIntelClaimGreen);
    }

    private static int pixels(AreaData area) {
        return (area.bottomRight().getX() - area.topLeft().getX() + 1)
                * (area.bottomRight().getY() - area.topLeft().getY() + 1);
    }
}
