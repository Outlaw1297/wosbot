package dev.frostguard.tasks.combat.squads;

import java.awt.image.BufferedImage;

/**
 * The eyes of a hero in the hero list, in grey. It tells whether two cards show the same hero, also for heroes that
 * Frostguard has no name for. Level, stars and badges lie outside.
 */
record Portrait(int[] pixels) {

    private static final int LEFT = 16;
    private static final int TOP = 36;
    private static final int WIDTH = 56;
    private static final int HEIGHT = 28;
    private static final double SAME_HERO = 0.9;
    private static final double BLANK_DEVIATION = 6;

    static Portrait of(BufferedImage image, int cardLeft, int cardTop) {
        int[] pixels = new int[WIDTH * HEIGHT];
        for (int y = 0; y < HEIGHT; y++) {
            for (int x = 0; x < WIDTH; x++) {
                int rgb = image.getRGB(cardLeft + LEFT + x, cardTop + TOP + y);
                pixels[y * WIDTH + x] = ((rgb >> 16 & 0xFF) + (rgb >> 8 & 0xFF) + (rgb & 0xFF)) / 3;
            }
        }
        return new Portrait(pixels);
    }

    /** The last row of the list can have empty places. */
    boolean isBlank() {
        return deviation() < BLANK_DEVIATION;
    }

    boolean isSameHero(Portrait other) {
        double mean = mean();
        double otherMean = other.mean();
        double sum = 0;
        for (int index = 0; index < pixels.length; index++) {
            sum += (pixels[index] - mean) * (other.pixels[index] - otherMean);
        }
        return sum / pixels.length > SAME_HERO * deviation() * other.deviation();
    }

    private double mean() {
        double sum = 0;
        for (int pixel : pixels) {
            sum += pixel;
        }
        return sum / pixels.length;
    }

    private double deviation() {
        double mean = mean();
        double sum = 0;
        for (int pixel : pixels) {
            sum += (pixel - mean) * (pixel - mean);
        }
        return Math.sqrt(sum / pixels.length);
    }
}
