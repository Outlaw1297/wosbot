package dev.frostguard.tasks.lifecycle;

import java.awt.image.BufferedImage;

/**
 * The content-update splash keeps the Whiteout logo and a partial cyan
 * progress bar while the game is still downloading. That screen is not a
 * failed home check.
 */
final class StartupBootSplash {

    private StartupBootSplash() {
    }

    static boolean stillLoading(BufferedImage image) {
        if (image == null || image.getWidth() < 100 || image.getHeight() < 100) {
            return false;
        }
        return count(image, 0.07, 0.89, 0.30, 0.92, StartupBootSplash::isProgressCyan) >= 400
                && count(image, 0.28, 0.18, 0.72, 0.32, StartupBootSplash::isLogoYellow) >= 200;
    }

    private static int count(BufferedImage image, double left, double top,
            double right, double bottom, PixelMatcher matcher) {
        int x1 = (int) Math.round(image.getWidth() * left);
        int y1 = (int) Math.round(image.getHeight() * top);
        int x2 = Math.min(image.getWidth(), (int) Math.round(image.getWidth() * right));
        int y2 = Math.min(image.getHeight(), (int) Math.round(image.getHeight() * bottom));
        int matched = 0;
        for (int y = y1; y < y2; y++) {
            for (int x = x1; x < x2; x++) {
                if (matcher.matches(image.getRGB(x, y))) {
                    matched++;
                }
            }
        }
        return matched;
    }

    private static boolean isProgressCyan(int rgb) {
        int red = rgb >> 16 & 0xFF;
        int green = rgb >> 8 & 0xFF;
        int blue = rgb & 0xFF;
        return red < 90 && green > 120 && blue > 200;
    }

    private static boolean isLogoYellow(int rgb) {
        int red = rgb >> 16 & 0xFF;
        int green = rgb >> 8 & 0xFF;
        int blue = rgb & 0xFF;
        return red > 220 && green > 140 && blue < 100;
    }

    private interface PixelMatcher {
        boolean matches(int rgb);
    }
}
