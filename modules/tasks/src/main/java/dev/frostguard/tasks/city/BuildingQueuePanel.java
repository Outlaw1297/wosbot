package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.AreaData;
import java.awt.image.BufferedImage;

/**
 * The left building-queue menu. Its header fill is navy, about (34, 54, 94).
 * The open building-queue fixture holds about 2716 navy pixels in
 * (40, 320)-(180, 350). Selected city buildings without that menu still hold
 * about 1986-2044 navy pixels in the same box, so a threshold of 1000 treated
 * the city as already open and skipped the handle tap. Tapping the handle
 * while the menu is truly open closes it.
 */
final class BuildingQueuePanel {

    static final AreaData HEADER = AreaData.of(40, 320, 180, 350);
    static final int MIN_NAVY_PIXELS = 2400;

    private BuildingQueuePanel() {
    }

    static boolean isOpen(BufferedImage image) {
        return navyPixels(image) >= MIN_NAVY_PIXELS;
    }

    static int navyPixels(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        int x0 = Math.max(0, HEADER.topLeft().getX());
        int y0 = Math.max(0, HEADER.topLeft().getY());
        int x1 = Math.min(HEADER.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(HEADER.bottomRight().getY(), image.getHeight());
        int navy = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int rgb = image.getRGB(x, y);
                if (isPanelNavy((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    navy++;
                }
            }
        }
        return navy;
    }

    static boolean isPanelNavy(int red, int green, int blue) {
        return red < 80 && green < 110 && blue > 70 && blue < 150 && blue > red + 25;
    }
}
