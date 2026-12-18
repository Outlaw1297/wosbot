package dev.frostguard.tasks.pets;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import java.awt.image.BufferedImage;

/**
 * The Marketplace reopens on the sub-tab the player used last, so it can show the
 * Mark of Revival Shop, which has no weekly refresh banner and no free scroll. The
 * selected sub-tab pill is light blue (about RGB 140,196,255) and the other one dark
 * navy (about 11,42,77) on both 2026-12-18 frames. The sample sits at the left end of
 * the Life Essence Shop pill, before its label, so text never enters it.
 */
final class LifeEssenceMarketplace {

    static final PointData LIFE_ESSENCE_SHOP_TAB = new PointData(200, 240);
    static final AreaData LIFE_ESSENCE_SHOP_SAMPLE = AreaData.of(52, 222, 88, 258);
    /** 1296 sample pixels: all of them are selected fill on the selected frame, none on the other. */
    static final int MIN_SELECTED_PIXELS = 1000;

    private LifeEssenceMarketplace() {
    }

    static boolean lifeEssenceShopSelected(BufferedImage image) {
        return selectedPixels(image) >= MIN_SELECTED_PIXELS;
    }

    static int selectedPixels(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        int x0 = Math.max(0, LIFE_ESSENCE_SHOP_SAMPLE.topLeft().getX());
        int y0 = Math.max(0, LIFE_ESSENCE_SHOP_SAMPLE.topLeft().getY());
        int x1 = Math.min(LIFE_ESSENCE_SHOP_SAMPLE.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(LIFE_ESSENCE_SHOP_SAMPLE.bottomRight().getY(), image.getHeight());
        int selected = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                int rgb = image.getRGB(x, y);
                if (isSelectedFill((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    selected++;
                }
            }
        }
        return selected;
    }

    static boolean isSelectedFill(int red, int green, int blue) {
        return blue > 220 && green > 160 && red > 100;
    }
}
