package dev.frostguard.vision.match;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

/**
 * Compares only the white pixels of a short label with a reference glyph mask.
 * Ignoring the background keeps the score stable when the scene behind the label
 * changes, which defeats color template matching for floating labels.
 */
public final class WhiteGlyphMatcher {

    private final int width;
    private final int height;
    private final boolean[] reference;
    private final int referenceCount;

    private WhiteGlyphMatcher(BufferedImage mask) {
        width = mask.getWidth();
        height = mask.getHeight();
        reference = new boolean[width * height];
        int count = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                boolean on = isWhite(mask.getRGB(x, y));
                reference[y * width + x] = on;
                if (on) {
                    count++;
                }
            }
        }
        if (count == 0) {
            throw new IllegalArgumentException("Glyph mask has no white pixels");
        }
        referenceCount = count;
    }

    public static WhiteGlyphMatcher fromResource(String path) {
        try (InputStream stream = WhiteGlyphMatcher.class.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalArgumentException("Missing glyph mask " + path);
            }
            return new WhiteGlyphMatcher(ImageIO.read(stream));
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /**
     * Best Dice overlap, from 0 to 1, with the mask's top-left corner within
     * {@code slack} pixels of {@code (left, top)}.
     */
    public double score(BufferedImage frame, int left, int top, int slack) {
        int x0 = left - slack;
        int y0 = top - slack;
        int areaWidth = width + 2 * slack;
        int areaHeight = height + 2 * slack;
        if (frame == null || x0 < 0 || y0 < 0
                || x0 + areaWidth > frame.getWidth() || y0 + areaHeight > frame.getHeight()) {
            return 0;
        }
        boolean[] area = new boolean[areaWidth * areaHeight];
        for (int y = 0; y < areaHeight; y++) {
            for (int x = 0; x < areaWidth; x++) {
                area[y * areaWidth + x] = isWhite(frame.getRGB(x0 + x, y0 + y));
            }
        }
        double best = 0;
        for (int dy = 0; dy <= 2 * slack; dy++) {
            for (int dx = 0; dx <= 2 * slack; dx++) {
                int count = 0;
                int overlap = 0;
                for (int y = 0; y < height; y++) {
                    int areaRow = (y + dy) * areaWidth + dx;
                    int maskRow = y * width;
                    for (int x = 0; x < width; x++) {
                        if (area[areaRow + x]) {
                            count++;
                            if (reference[maskRow + x]) {
                                overlap++;
                            }
                        }
                    }
                }
                best = Math.max(best, 2.0 * overlap / (count + referenceCount));
            }
        }
        return best;
    }

    private static boolean isWhite(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return red > 220 && green > 220 && blue > 210;
    }
}
