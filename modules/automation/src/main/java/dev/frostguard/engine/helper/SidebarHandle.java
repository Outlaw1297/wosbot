package dev.frostguard.engine.helper;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.AreaData;

/**
 * The white arrow on the collapsed left sidebar. A city around furnace 7 has no sidebar yet, so a
 * tap there selects a building instead. On saved Home and World frames the arrow has 717 or more
 * white pixels; Home frames of cities up to furnace 7 have at most 62 there.
 */
public final class SidebarHandle {

    static final AreaData AREA = AreaData.of(0, 500, 34, 605);
    static final int MIN_WHITE_PIXELS = 400;
    private static final int WHITE = 225;

    private SidebarHandle() {
    }

    /** Only meaningful while a Home or World anchor is on the same frame. */
    public static boolean isVisible(BufferedImage frame) {
        return whitePixels(frame) >= MIN_WHITE_PIXELS;
    }

    static int whitePixels(BufferedImage frame) {
        int white = 0;
        int right = Math.min(AREA.bottomRight().getX(), frame.getWidth());
        int bottom = Math.min(AREA.bottomRight().getY(), frame.getHeight());
        for (int y = AREA.topLeft().getY(); y < bottom; y++) {
            for (int x = AREA.topLeft().getX(); x < right; x++) {
                int rgb = frame.getRGB(x, y);
                if (((rgb >> 16) & 0xff) > WHITE && ((rgb >> 8) & 0xff) > WHITE && (rgb & 0xff) > WHITE) {
                    white++;
                }
            }
        }
        return white;
    }
}
