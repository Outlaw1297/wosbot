package dev.frostguard.tasks.exploration;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.PointData;

/**
 * The weekly Quick Deploy prompt puts an empty grey checkbox left of
 * "Don't show this again this week!". On the 9 November 2026 frame that
 * square is about 36 pixels wide and centered near (191, 712). The dialog
 * background is lighter and the label is darker, so neither is part of the
 * square.
 */
final class LabyrinthQuickDeployPrompt {

    private static final int SEARCH_LEFT = 150;
    private static final int SEARCH_TOP = 660;
    private static final int SEARCH_RIGHT = 260;
    private static final int SEARCH_BOTTOM = 760;
    private static final int MIN_PIXELS = 400;
    private static final int MAX_PIXELS = 1800;
    private static final int MIN_SIDE = 24;
    private static final int MAX_SIDE = 52;

    private LabyrinthQuickDeployPrompt() {
    }

    static PointData locateCheckbox(BufferedImage frame) {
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

        boolean[][] box = new boolean[width][height];
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                box[x][y] = isEmptyBox(frame.getRGB(x, y));
            }
        }

        boolean[][] seen = new boolean[width][height];
        PointData best = null;
        int bestCount = 0;
        for (int y = SEARCH_TOP; y < y1; y++) {
            for (int x = SEARCH_LEFT; x < x1; x++) {
                if (!box[x][y] || seen[x][y]) {
                    continue;
                }
                Component component = flood(box, seen, x, y, x1, y1);
                if (component.plausible() && component.count > bestCount) {
                    bestCount = component.count;
                    best = new PointData(component.centerX(), component.centerY());
                }
            }
        }
        return best;
    }

    private static boolean isEmptyBox(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return red >= 130 && red <= 175
                && green >= 160 && green <= 205
                && blue >= 175 && blue <= 215
                && blue > red + 25
                && green > red + 20;
    }

    private static Component flood(boolean[][] box, boolean[][] seen, int startX, int startY,
            int xLimit, int yLimit) {
        int capacity = box.length * box[0].length;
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
            tail = enqueue(box, seen, xs, ys, tail, x - 1, y, xLimit, yLimit);
            tail = enqueue(box, seen, xs, ys, tail, x + 1, y, xLimit, yLimit);
            tail = enqueue(box, seen, xs, ys, tail, x, y - 1, xLimit, yLimit);
            tail = enqueue(box, seen, xs, ys, tail, x, y + 1, xLimit, yLimit);
        }
        return component;
    }

    private static int enqueue(boolean[][] box, boolean[][] seen, int[] xs, int[] ys, int tail,
            int x, int y, int xLimit, int yLimit) {
        if (x < SEARCH_LEFT || y < SEARCH_TOP || x >= xLimit || y >= yLimit || !box[x][y] || seen[x][y]) {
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

        private int centerX() {
            return minX + (maxX - minX + 1) / 2;
        }

        private int centerY() {
            return minY + (maxY - minY + 1) / 2;
        }

        private boolean plausible() {
            int width = maxX - minX + 1;
            int height = maxY - minY + 1;
            return count >= MIN_PIXELS && count <= MAX_PIXELS
                    && width >= MIN_SIDE && width <= MAX_SIDE
                    && height >= MIN_SIDE && height <= MAX_SIDE;
        }
    }
}
