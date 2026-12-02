package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import dev.frostguard.api.domain.PointData;

/**
 * An idle selected building shows Zzz and three hexes: Details, Upgrade, Train.
 * The guide hand can cover the Upgrade arrow. The tap still uses that middle
 * hex when its blue fill is large enough, at the height of the two outer hexes.
 * When the hand removes the middle fill, the tap is the midpoint of Details
 * and Train. The vehicle icon can widen the Train hex, so that hex may be
 * wider than the other two.
 * <p>
 * A busy building replaces Upgrade with Finish and Speedup, so the row is
 * Details, Finish, Speedup, Train. That row is not an upgrade tap. The inner
 * two sit lower than the outer two, which is also why a three-hex match must
 * not be taken from them.
 */
final class CityUpgradeAction {

    private static final int SEARCH_LEFT = 150;
    private static final int SEARCH_TOP = 780;
    private static final int SEARCH_RIGHT = 560;
    private static final int SEARCH_BOTTOM = 950;
    private static final int MIN_PIXELS = 3500;
    private static final int MAX_PIXELS = 7000;
    private static final int MIN_WIDTH = 70;
    /** Train can merge with the vehicle icon and reach about 138px. Two hexes are wider. */
    private static final int MAX_WIDTH = 150;
    private static final int MIN_HEIGHT = 70;
    private static final int MAX_HEIGHT = 120;
    private static final int MIN_GAP = 90;
    private static final int MAX_GAP = 170;
    private static final int BUSY_ROW_HEXES = 4;
    /** Finish and Speedup sit lower than Details and Train, about 70px on the busy row. */
    private static final int BUSY_ROW_Y_SPAN = 90;
    /** White countdown digits on the full 720x1280 frame, measured on the active building. */
    private static final int CLOCK_LEFT = 300;
    private static final int CLOCK_TOP = 640;
    private static final int CLOCK_RIGHT = 450;
    private static final int CLOCK_BOTTOM = 700;
    private static final int CLOCK_MIN_LIGHT = 200;

    private CityUpgradeAction() {
    }

    static final class Decision {
        private final PointData upgrade;
        private final boolean busy;

        private Decision(PointData upgrade, boolean busy) {
            this.upgrade = upgrade;
            this.busy = busy;
        }

        PointData upgrade() {
            return upgrade;
        }

        boolean busy() {
            return busy;
        }
    }

    static PointData locate(BufferedImage frame) {
        return inspect(frame).upgrade();
    }

    static boolean isBusyConstructionRow(BufferedImage frame) {
        return inspect(frame).busy();
    }

    static Decision inspect(BufferedImage frame) {
        if (frame == null) {
            return new Decision(null, false);
        }
        int width = frame.getWidth();
        int height = frame.getHeight();
        if (width <= 0 || height <= 0 || width > 4096 || height > 4096) {
            return new Decision(null, false);
        }
        int x1 = Math.min(width, SEARCH_RIGHT);
        int y1 = Math.min(height, SEARCH_BOTTOM);
        if (x1 <= SEARCH_LEFT || y1 <= SEARCH_TOP) {
            return new Decision(null, false);
        }

        boolean[][] blue = new boolean[width][height];
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                blue[x][y] = isHex(frame.getRGB(x, y));
            }
        }

        boolean[][] seen = new boolean[width][height];
        List<Component> hexes = new ArrayList<>();
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                if (!blue[x][y] || seen[x][y]) {
                    continue;
                }
                Component component = flood(blue, seen, x, y, width, height);
                if (component.plausible()) {
                    hexes.add(component);
                }
            }
        }
        hexes.sort(Comparator.comparingInt(Component::centerX));
        if (busyRow(hexes)) {
            return new Decision(null, true);
        }
        Component bestLeft = null;
        Component bestMiddle = null;
        Component bestRight = null;
        int bestPixels = 0;
        for (int i = 0; i + 2 < hexes.size(); i++) {
            Component left = hexes.get(i);
            Component middle = hexes.get(i + 1);
            Component right = hexes.get(i + 2);
            int leftGap = middle.centerX() - left.centerX();
            int rightGap = right.centerX() - middle.centerX();
            int rowY = (left.centerY() + right.centerY()) / 2;
            if (leftGap < MIN_GAP || leftGap > MAX_GAP || rightGap < MIN_GAP || rightGap > MAX_GAP) {
                continue;
            }
            if (Math.abs(left.centerY() - right.centerY()) > 30 || Math.abs(middle.centerY() - rowY) > 60) {
                continue;
            }
            int pixels = left.count + middle.count + right.count;
            if (pixels > bestPixels) {
                bestPixels = pixels;
                bestLeft = left;
                bestMiddle = middle;
                bestRight = right;
            }
        }
        if (bestMiddle != null) {
            int rowY = (bestLeft.centerY() + bestRight.centerY()) / 2;
            return new Decision(new PointData(bestMiddle.centerX(), rowY), false);
        }
        PointData coveredMiddle = midpointWhenMiddleIsCovered(hexes);
        if (coveredMiddle != null) {
            return new Decision(coveredMiddle, false);
        }
        if (countdownVisible(frame)) {
            return new Decision(null, true);
        }
        return new Decision(null, false);
    }

    /**
     * An active building shows the countdown over the building and no upgrade
     * row. The idle upgrade row has no white digits in this band.
     */
    private static boolean countdownVisible(BufferedImage frame) {
        int x1 = Math.min(frame.getWidth(), CLOCK_RIGHT);
        int y1 = Math.min(frame.getHeight(), CLOCK_BOTTOM);
        if (x1 <= CLOCK_LEFT || y1 <= CLOCK_TOP) {
            return false;
        }
        int light = 0;
        for (int y = CLOCK_TOP; y < y1; y++) {
            for (int x = CLOCK_LEFT; x < x1; x++) {
                int rgb = frame.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blue = rgb & 0xFF;
                if (red > 210 && green > 210 && blue > 210) {
                    light++;
                }
            }
        }
        return light >= CLOCK_MIN_LIGHT;
    }

    /**
     * Four single-slot hexes are Details, Finish, Speedup, and Train. Finish
     * and Speedup are lower, so the row is one band rather than one exact Y.
     */
    private static boolean busyRow(List<Component> hexes) {
        for (int i = 0; i + BUSY_ROW_HEXES - 1 < hexes.size(); i++) {
            Component first = hexes.get(i);
            boolean spaced = true;
            int minY = first.centerY();
            int maxY = first.centerY();
            for (int step = 1; step < BUSY_ROW_HEXES; step++) {
                Component previous = hexes.get(i + step - 1);
                Component current = hexes.get(i + step);
                int gap = current.centerX() - previous.centerX();
                if (gap < MIN_GAP || gap > MAX_GAP) {
                    spaced = false;
                    break;
                }
                minY = Math.min(minY, current.centerY());
                maxY = Math.max(maxY, current.centerY());
            }
            if (spaced && maxY - minY <= BUSY_ROW_Y_SPAN) {
                return true;
            }
        }
        return false;
    }

    /**
     * The guide hand can shrink the middle hex below the fill limit. Details
     * and Train stay a pair whose gap is two button slots, and the Upgrade
     * control is the point between them.
     */
    private static PointData midpointWhenMiddleIsCovered(List<Component> hexes) {
        Component bestLeft = null;
        Component bestRight = null;
        int bestPixels = 0;
        for (int i = 0; i < hexes.size(); i++) {
            for (int j = i + 1; j < hexes.size(); j++) {
                Component left = hexes.get(i);
                Component right = hexes.get(j);
                int gap = right.centerX() - left.centerX();
                if (gap < MIN_GAP * 2 || gap > MAX_GAP * 2) {
                    continue;
                }
                if (Math.abs(left.centerY() - right.centerY()) > 30) {
                    continue;
                }
                if (hexBetween(hexes, left, right)) {
                    continue;
                }
                int pixels = left.count + right.count;
                if (pixels > bestPixels) {
                    bestPixels = pixels;
                    bestLeft = left;
                    bestRight = right;
                }
            }
        }
        if (bestLeft == null) {
            return null;
        }
        return new PointData((bestLeft.centerX() + bestRight.centerX()) / 2,
                (bestLeft.centerY() + bestRight.centerY()) / 2);
    }

    private static boolean hexBetween(List<Component> hexes, Component left, Component right) {
        int rowY = (left.centerY() + right.centerY()) / 2;
        for (Component hex : hexes) {
            if (hex == left || hex == right) {
                continue;
            }
            if (hex.centerX() > left.centerX() && hex.centerX() < right.centerX()
                    && Math.abs(hex.centerY() - rowY) <= BUSY_ROW_Y_SPAN) {
                return true;
            }
        }
        return false;
    }

    private static boolean isHex(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return blue > 150 && blue > red + 40 && blue > green + 20 && green > 70;
    }

    private static Component flood(boolean[][] blue, boolean[][] seen, int startX, int startY,
            int width, int height) {
        int capacity = width * height;
        int[] xs = new int[capacity];
        int[] ys = new int[capacity];
        int head = 0;
        int tail = 0;
        xs[tail] = startX;
        ys[tail] = startY;
        tail++;
        seen[startX][startY] = true;

        int xLimit = Math.min(width, SEARCH_RIGHT);
        int yLimit = Math.min(height, SEARCH_BOTTOM);
        Component component = new Component(startX, startY);
        while (head < tail) {
            int x = xs[head];
            int y = ys[head];
            head++;
            component.include(x, y);
            tail = enqueue(blue, seen, xs, ys, tail, x - 1, y, xLimit, yLimit);
            tail = enqueue(blue, seen, xs, ys, tail, x + 1, y, xLimit, yLimit);
            tail = enqueue(blue, seen, xs, ys, tail, x, y - 1, xLimit, yLimit);
            tail = enqueue(blue, seen, xs, ys, tail, x, y + 1, xLimit, yLimit);
        }
        return component;
    }

    private static int enqueue(boolean[][] blue, boolean[][] seen, int[] xs, int[] ys, int tail,
            int x, int y, int xLimit, int yLimit) {
        if (x < SEARCH_LEFT || y < SEARCH_TOP || x >= xLimit || y >= yLimit || !blue[x][y] || seen[x][y]) {
            return tail;
        }
        seen[x][y] = true;
        xs[tail] = x;
        ys[tail] = y;
        return tail + 1;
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

        private int width() {
            return maxX - minX + 1;
        }

        private int height() {
            return maxY - minY + 1;
        }

        private int centerX() {
            return minX + width() / 2;
        }

        private int centerY() {
            return minY + height() / 2;
        }

        private boolean plausible() {
            return count >= MIN_PIXELS && count <= MAX_PIXELS
                    && width() >= MIN_WIDTH && width() <= MAX_WIDTH
                    && height() >= MIN_HEIGHT && height() <= MAX_HEIGHT;
        }
    }
}
