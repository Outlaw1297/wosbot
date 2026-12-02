package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.PointData;

/**
 * The construction guide can leave a hammer bubble on the recommended building
 * after the idle-queue row is tapped. That bubble is a white plate with a dark
 * hammer, measured on a 720x1280 city at about (358, 573). Right-side event
 * icons and the bottom bar are outside the search.
 */
final class CityUpgradeMarker {

    private static final int SEARCH_LEFT = 40;
    private static final int SEARCH_TOP = 220;
    private static final int SEARCH_RIGHT = 560;
    private static final int SEARCH_BOTTOM = 980;
    private static final int MIN_WHITE = 700;
    private static final int MAX_WHITE = 1800;
    private static final int MIN_WIDTH = 50;
    private static final int MAX_WIDTH = 110;
    private static final int MIN_HEIGHT = 55;
    private static final int MAX_HEIGHT = 120;
    private static final int MIN_DARK_INTERIOR = 1500;

    private CityUpgradeMarker() {
    }

    static PointData locate(BufferedImage frame) {
        if (frame == null) {
            return null;
        }
        int width = frame.getWidth();
        int height = frame.getHeight();
        int x1 = Math.min(width, SEARCH_RIGHT);
        int y1 = Math.min(height, SEARCH_BOTTOM);
        if (x1 <= SEARCH_LEFT || y1 <= SEARCH_TOP) {
            return null;
        }

        boolean[][] plate = new boolean[width][height];
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                plate[x][y] = isPlate(frame.getRGB(x, y));
            }
        }

        boolean[][] seen = new boolean[width][height];
        PointData best = null;
        int bestDark = 0;
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                if (!plate[x][y] || seen[x][y]) {
                    continue;
                }
                Component component = flood(plate, seen, x, y, width, height);
                if (!component.plausible()) {
                    continue;
                }
                int dark = darkInterior(frame, component);
                if (dark >= MIN_DARK_INTERIOR && dark > bestDark) {
                    bestDark = dark;
                    best = new PointData(component.centerX(), component.centerY());
                }
            }
        }
        return best;
    }

    private static boolean isPlate(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return red > 220 && green > 220 && blue > 210 && Math.abs(red - blue) < 30;
    }

    private static boolean isHammer(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return red < 100 && green < 100 && blue < 110;
    }

    private static int darkInterior(BufferedImage frame, Component component) {
        int dark = 0;
        for (int y = component.minY; y <= component.maxY; y++) {
            for (int x = component.minX; x <= component.maxX; x++) {
                if (isHammer(frame.getRGB(x, y))) {
                    dark++;
                }
            }
        }
        return dark;
    }

    private static Component flood(boolean[][] plate, boolean[][] seen, int startX, int startY,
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

        Component component = new Component(startX, startY);
        while (head < tail) {
            int x = xs[head];
            int y = ys[head];
            head++;
            component.include(x, y);
            if (x > SEARCH_LEFT && plate[x - 1][y] && !seen[x - 1][y]) {
                seen[x - 1][y] = true;
                xs[tail] = x - 1;
                ys[tail] = y;
                tail++;
            }
            if (x + 1 < width && plate[x + 1][y] && !seen[x + 1][y]) {
                seen[x + 1][y] = true;
                xs[tail] = x + 1;
                ys[tail] = y;
                tail++;
            }
            if (y > SEARCH_TOP && plate[x][y - 1] && !seen[x][y - 1]) {
                seen[x][y - 1] = true;
                xs[tail] = x;
                ys[tail] = y - 1;
                tail++;
            }
            if (y + 1 < height && plate[x][y + 1] && !seen[x][y + 1]) {
                seen[x][y + 1] = true;
                xs[tail] = x;
                ys[tail] = y + 1;
                tail++;
            }
        }
        return component;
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
            return count >= MIN_WHITE && count <= MAX_WHITE
                    && width() >= MIN_WIDTH && width() <= MAX_WIDTH
                    && height() >= MIN_HEIGHT && height() <= MAX_HEIGHT;
        }
    }
}
