package dev.frostguard.engine.nav;

import java.awt.image.BufferedImage;
import java.util.Objects;

import dev.frostguard.api.domain.PointData;

/**
 * The Daily list footer checkbox, "Hide after mission completion".
 * When the list has settled at the bottom, that control rests in the same
 * strip on the saved 10 November frames and the 21 August hide on/off frames:
 * a bright green rounded square while checked, and a dark empty square while
 * clear. Completed-row buttons are a different neon green and are ignored.
 */
public final class SidebarHideCompletedBox {

    private static final int SEARCH_LEFT = 370;
    private static final int SEARCH_TOP = 860;
    private static final int SEARCH_RIGHT = 440;
    private static final int SEARCH_BOTTOM = 940;

    public enum State {
        CHECKED,
        UNCHECKED,
        ABSENT
    }

    public record Control(State state, PointData center) {
        public Control {
            Objects.requireNonNull(state, "state");
            if (state == State.ABSENT && center != null) {
                throw new IllegalArgumentException("An absent checkbox has no center");
            }
            if (state != State.ABSENT && center == null) {
                throw new IllegalArgumentException("A visible checkbox requires a center");
            }
        }

        static Control absent() {
            return new Control(State.ABSENT, null);
        }
    }

    private SidebarHideCompletedBox() {
    }

    public static Control locate(BufferedImage frame) {
        if (frame == null) {
            return Control.absent();
        }
        PointData checked = locateChecked(frame);
        if (checked != null) {
            return new Control(State.CHECKED, checked);
        }
        PointData clear = locateUnchecked(frame);
        if (clear != null) {
            return new Control(State.UNCHECKED, clear);
        }
        return Control.absent();
    }

    private static PointData locateChecked(BufferedImage frame) {
        return locate(frame, SidebarHideCompletedBox::isCheckedFill, 180, 400, 20, 32, 16, 26);
    }

    private static PointData locateUnchecked(BufferedImage frame) {
        return locate(frame, SidebarHideCompletedBox::isEmptyFill, 900, 1600, 32, 42, 32, 42);
    }

    private static PointData locate(BufferedImage frame, PixelMatch match,
                                    int minPixels, int maxPixels,
                                    int minWidth, int maxWidth,
                                    int minHeight, int maxHeight) {
        int width = frame.getWidth();
        int height = frame.getHeight();
        int x1 = Math.min(width, SEARCH_RIGHT + 1);
        int y1 = Math.min(height, SEARCH_BOTTOM + 1);
        if (x1 <= SEARCH_LEFT || y1 <= SEARCH_TOP) {
            return null;
        }

        boolean[][] hit = new boolean[width][height];
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                hit[x][y] = match.matches(frame.getRGB(x, y));
            }
        }

        boolean[][] seen = new boolean[width][height];
        PointData best = null;
        int bestCount = 0;
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                if (!hit[x][y] || seen[x][y]) {
                    continue;
                }
                Component component = flood(hit, seen, x, y, x1, y1);
                if (component.plausible(minPixels, maxPixels, minWidth, maxWidth, minHeight, maxHeight)
                        && component.count > bestCount) {
                    bestCount = component.count;
                    best = new PointData(component.centerX(), component.centerY());
                }
            }
        }
        return best;
    }

    /** Footer green is brighter and less neon than a completed row's check button. */
    private static boolean isCheckedFill(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return green >= 170 && red >= 70 && red <= 190
                && green > red + 40 && green > blue + 25 && blue >= 50;
    }

    /** Empty square interior on the dark Daily panel. */
    private static boolean isEmptyFill(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return red < 55 && green < 60 && blue > red + 15 && blue < 90 && blue > green;
    }

    private static Component flood(boolean[][] hit, boolean[][] seen, int startX, int startY,
                                   int xLimit, int yLimit) {
        int capacity = (SEARCH_RIGHT - SEARCH_LEFT + 1) * (SEARCH_BOTTOM - SEARCH_TOP + 1);
        int[] xs = new int[capacity];
        int[] ys = new int[capacity];
        int head = 0;
        int tail = 0;
        xs[tail] = startX;
        ys[tail] = startY;
        tail++;
        seen[startX][startY] = true;

        Component component = new Component(startX, startY);
        while (head < tail) {
            int x = xs[head];
            int y = ys[head];
            head++;
            component.include(x, y);
            for (int dy = -1; dy <= 1; dy++) {
                for (int dx = -1; dx <= 1; dx++) {
                    if (dx == 0 && dy == 0) {
                        continue;
                    }
                    tail = enqueue(hit, seen, xs, ys, tail, x + dx, y + dy, xLimit, yLimit);
                }
            }
        }
        return component;
    }

    private static int enqueue(boolean[][] hit, boolean[][] seen, int[] xs, int[] ys, int tail,
                               int x, int y, int xLimit, int yLimit) {
        if (x < SEARCH_LEFT || y < SEARCH_TOP || x >= xLimit || y >= yLimit || !hit[x][y] || seen[x][y]) {
            return tail;
        }
        seen[x][y] = true;
        xs[tail] = x;
        ys[tail] = y;
        return tail + 1;
    }

    @FunctionalInterface
    private interface PixelMatch {
        boolean matches(int rgb);
    }

    private static final class Component {
        private int minX;
        private int minY;
        private int maxX;
        private int maxY;
        private int count;

        private Component(int x, int y) {
            minX = maxX = x;
            minY = maxY = y;
        }

        private void include(int x, int y) {
            count++;
            if (x < minX) {
                minX = x;
            }
            if (y < minY) {
                minY = y;
            }
            if (x > maxX) {
                maxX = x;
            }
            if (y > maxY) {
                maxY = y;
            }
        }

        private int centerX() {
            return minX + (maxX - minX + 1) / 2;
        }

        private int centerY() {
            return minY + (maxY - minY + 1) / 2;
        }

        private boolean plausible(int minPixels, int maxPixels, int minWidth, int maxWidth,
                                  int minHeight, int maxHeight) {
            int width = maxX - minX + 1;
            int height = maxY - minY + 1;
            return count >= minPixels && count <= maxPixels
                    && width >= minWidth && width <= maxWidth
                    && height >= minHeight && height <= maxHeight;
        }
    }
}
