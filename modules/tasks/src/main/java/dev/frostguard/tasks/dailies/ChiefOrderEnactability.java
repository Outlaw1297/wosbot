package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.util.Locale;

import dev.frostguard.api.domain.PointData;

/**
 * Decides whether a Chief Order detail page can be enacted.
 *
 * <p>The Enact word is printed on both the active blue control and the grey
 * control. A grey control means the order is present but cannot be used.
 * The status sentence is only supporting evidence, because a misread must
 * not make a blue control look blocked.
 */
final class ChiefOrderEnactability {

    private ChiefOrderEnactability() {
    }

    static boolean blockedByStatus(String reading) {
        String normalized = reading == null
                ? ""
                : reading.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ");
        return normalized.contains("no") && normalized.contains("sick");
    }

    static boolean controlEnabled(BufferedImage frame, PointData text) {
        if (frame == null || text == null) {
            return false;
        }
        int x0 = clamp(text.getX() - 90, 0, frame.getWidth() - 1);
        int y0 = clamp(text.getY() - 28, 0, frame.getHeight() - 1);
        int x1 = clamp(text.getX() + 90, 0, frame.getWidth() - 1);
        int y1 = clamp(text.getY() + 28, 0, frame.getHeight() - 1);
        int blue = 0;
        int grey = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int rgb = frame.getRGB(x, y);
                int red = (rgb >> 16) & 0xFF;
                int green = (rgb >> 8) & 0xFF;
                int blueChannel = rgb & 0xFF;
                if (red > 210 && green > 210 && blueChannel > 210) {
                    continue;
                }
                if (blueChannel >= 140 && blueChannel > red + 25 && blueChannel > green + 5) {
                    blue++;
                } else if (Math.abs(red - green) < 28
                        && Math.abs(green - blueChannel) < 28
                        && red >= 90 && red <= 190) {
                    grey++;
                }
            }
        }
        return blue >= 40 && blue > grey;
    }

    private static int clamp(int value, int low, int high) {
        return Math.max(low, Math.min(high, value));
    }
}
