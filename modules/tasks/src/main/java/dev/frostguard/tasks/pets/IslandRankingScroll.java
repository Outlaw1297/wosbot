package dev.frostguard.tasks.pets;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.PointData;

/**
 * Scroll stroke for the Island Prosperity ranking.
 *
 * <p>The self rank is pinned along the bottom of that list. A drag that
 * starts on the pin does not move the rows above it. The stroke stays in
 * the chief-name rows, and a second stroke starts higher when the first
 * one leaves the sampled rows unchanged.
 */
final class IslandRankingScroll {

    static final PointData START = new PointData(320, 860);
    static final PointData END = new PointData(320, 480);
    static final PointData RETRY_START = new PointData(320, 720);
    static final PointData RETRY_END = new PointData(320, 400);
    static final int DURATION_MS = 700;

    /** Chief-name band. The pinned self row and the podium stay outside it. */
    static final int SAMPLE_LEFT = 180;
    static final int SAMPLE_TOP = 620;
    static final int SAMPLE_RIGHT = 520;
    static final int SAMPLE_BOTTOM = 960;

    private static final int SAMPLE_STEP = 4;
    private static final int MOVED_PERCENT = 8;

    private IslandRankingScroll() {
    }

    static boolean moved(BufferedImage before, BufferedImage after) {
        if (before == null || after == null
                || before.getWidth() != after.getWidth()
                || before.getHeight() != after.getHeight()) {
            return true;
        }
        int x0 = clamp(SAMPLE_LEFT, 0, before.getWidth() - 1);
        int y0 = clamp(SAMPLE_TOP, 0, before.getHeight() - 1);
        int x1 = clamp(SAMPLE_RIGHT, 0, before.getWidth() - 1);
        int y1 = clamp(SAMPLE_BOTTOM, 0, before.getHeight() - 1);
        int samples = 0;
        int changed = 0;
        for (int y = y0; y <= y1; y += SAMPLE_STEP) {
            for (int x = x0; x <= x1; x += SAMPLE_STEP) {
                samples++;
                if (before.getRGB(x, y) != after.getRGB(x, y)) {
                    changed++;
                }
            }
        }
        return samples > 0 && changed * 100 >= samples * MOVED_PERCENT;
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }
}
