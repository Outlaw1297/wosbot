package dev.frostguard.tasks.pets;

import dev.frostguard.api.domain.AreaData;
import java.awt.image.BufferedImage;

/**
 * The My Island header is the loaded scene. On the saved island frames the
 * title pill at (80, 18)-(240, 52) holds about 1072 near-white pixels. A city
 * frame in that box stays near 350, so a capture before the header appears is
 * not an empty island.
 */
final class LifeEssenceIsland {

    static final AreaData HEADER = AreaData.of(80, 18, 240, 52);
    static final int MIN_HEADER_PIXELS = 500;

    private LifeEssenceIsland() {
    }

    static boolean headerVisible(BufferedImage image) {
        return headerPixels(image) >= MIN_HEADER_PIXELS;
    }

    static int headerPixels(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        int x0 = Math.max(0, HEADER.topLeft().getX());
        int y0 = Math.max(0, HEADER.topLeft().getY());
        int x1 = Math.min(HEADER.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(HEADER.bottomRight().getY(), image.getHeight());
        int white = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int rgb = image.getRGB(x, y);
                if (isHeaderWhite((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    white++;
                }
            }
        }
        return white;
    }

    static boolean isHeaderWhite(int red, int green, int blue) {
        return red > 220 && green > 220 && blue > 220;
    }
}
