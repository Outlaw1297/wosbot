package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.GameColors;

/**
 * Bottom "Replenish All" on Obtain more. Blue means owned items can cover the
 * shortfall. Grey means only gem purchases remain; do not tap Buy & Use.
 */
final class ReplenishAllButton {

    static final PointData TOP_LEFT = new PointData(180, 1070);
    static final PointData BOTTOM_RIGHT = new PointData(535, 1195);

    /** Enabled blue fill on the July research Obtain more fixture. */
    static final int ENABLED_BLUE_MIN_PIXELS = 800;
    /** Dark/grey body still present when the control is disabled. */
    static final int DISABLED_BODY_MIN_PIXELS = 400;

    enum State {
        ENABLED,
        DISABLED,
        ABSENT
    }

    private ReplenishAllButton() {
    }

    static State classify(BufferedImage frame) {
        if (frame == null) {
            return State.ABSENT;
        }
        int blue = 0;
        int body = 0;
        int x0 = Math.max(0, TOP_LEFT.getX());
        int y0 = Math.max(0, TOP_LEFT.getY());
        int x1 = Math.min(frame.getWidth() - 1, BOTTOM_RIGHT.getX());
        int y1 = Math.min(frame.getHeight() - 1, BOTTOM_RIGHT.getY());
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int rgb = frame.getRGB(x, y);
                if (GameColors.isReplenishAllBlue(rgb)) {
                    blue++;
                } else if (GameColors.isArenaChallengeGrey(rgb)
                        || GameColors.isArenaChallengeDark(rgb)) {
                    body++;
                }
            }
        }
        return classifyCounts(blue, body);
    }

    static State classifyCounts(int bluePixels, int bodyPixels) {
        if (bluePixels >= ENABLED_BLUE_MIN_PIXELS) {
            return State.ENABLED;
        }
        if (bodyPixels >= DISABLED_BODY_MIN_PIXELS) {
            return State.DISABLED;
        }
        return State.ABSENT;
    }
}
