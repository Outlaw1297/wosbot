package dev.frostguard.tasks.combat;

import java.awt.image.BufferedImage;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import dev.frostguard.api.domain.PointData;

/**
 * Remembers rallies that refused a march by the picture of the leader's name next to the join button.
 * Their place in the list changes with every rally that leaves and with every scroll. The memory is
 * short, because the same leader calls the next rally a few minutes later.
 */
final class BearTrapRefusedRallies {

    static final Duration MEMORY = Duration.ofSeconds(60);

    /** The leader's name, relative to the center of the join button. */
    private static final int NAME_LEFT = -352;
    private static final int NAME_WIDTH = 272;
    private static final int NAME_TOP = -128;
    private static final int NAME_HEIGHT = 26;
    private static final int TEXT_BRIGHTNESS_MAX = 180;
    private static final int TEXT_PIXELS_MIN = 60;
    private static final int SHIFT = 2;
    private static final double SAME_NAME = 0.8;

    private final Clock clock;
    private final List<Refusal> refusals = new ArrayList<>();

    BearTrapRefusedRallies(Clock clock) {
        this.clock = clock;
    }

    void add(BufferedImage frame, PointData joinButton) {
        refusals.add(new Refusal(frame, joinButton, clock.instant().plus(MEMORY)));
    }

    boolean contains(BufferedImage frame, PointData joinButton) {
        Instant now = clock.instant();
        refusals.removeIf(refusal -> !refusal.until().isAfter(now));
        return refusals.stream().anyMatch(refusal ->
                sameName(refusal.frame(), refusal.joinButton(), frame, joinButton));
    }

    static boolean sameName(BufferedImage first, PointData firstButton, BufferedImage second, PointData secondButton) {
        double best = 0;
        for (int dy = -SHIFT; dy <= SHIFT; dy++) {
            for (int dx = -SHIFT; dx <= SHIFT; dx++) {
                best = Math.max(best, overlap(first, firstButton, second, secondButton, dx, dy));
            }
        }
        return best >= SAME_NAME;
    }

    private static double overlap(BufferedImage first, PointData firstButton,
                                  BufferedImage second, PointData secondButton, int dx, int dy) {
        int both = 0;
        int either = 0;
        for (int y = NAME_TOP; y < NAME_TOP + NAME_HEIGHT; y++) {
            for (int x = NAME_LEFT; x < NAME_LEFT + NAME_WIDTH; x++) {
                boolean a = isText(first, firstButton.getX() + x, firstButton.getY() + y);
                boolean b = isText(second, secondButton.getX() + x + dx, secondButton.getY() + y + dy);
                both += a && b ? 1 : 0;
                either += a || b ? 1 : 0;
            }
        }
        return either < TEXT_PIXELS_MIN ? 0 : (double) both / either;
    }

    private static boolean isText(BufferedImage frame, int x, int y) {
        if (x < 0 || y < 0 || x >= frame.getWidth() || y >= frame.getHeight()) {
            return false;
        }
        int rgb = frame.getRGB(x, y);
        return ((rgb >> 16 & 0xFF) + (rgb >> 8 & 0xFF) + (rgb & 0xFF)) / 3 < TEXT_BRIGHTNESS_MAX;
    }

    private record Refusal(BufferedImage frame, PointData joinButton, Instant until) {
    }
}
