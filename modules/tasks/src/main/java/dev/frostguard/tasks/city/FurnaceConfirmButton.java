package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

/**
 * The requirements dialog keeps the word Upgrade on a grey button when the
 * furnace cannot be started. The 11 Nov 2026 grey fill measured (105, 112, 121).
 * An enabled building Upgrade fills the same kind of button with blue around
 * (77, 163, 249). Finish sits left of this region.
 */
final class FurnaceConfirmButton {

    static final int LEFT = 430;
    static final int TOP = 1172;
    static final int RIGHT = 680;
    static final int BOTTOM = 1246;
    /** A full blue button is thousands of pixels. The grey fill had none. */
    static final int MIN_BLUE_PIXELS = 200;

    private FurnaceConfirmButton() {
    }

    static boolean isEnabled(BufferedImage image) {
        return image != null && bluePixels(image) >= MIN_BLUE_PIXELS;
    }

    static int bluePixels(BufferedImage image) {
        if (image == null) {
            return 0;
        }
        int x1 = Math.min(RIGHT, image.getWidth());
        int y1 = Math.min(BOTTOM, image.getHeight());
        int blue = 0;
        for (int y = Math.max(0, TOP); y < y1; y++) {
            for (int x = Math.max(0, LEFT); x < x1; x++) {
                int rgb = image.getRGB(x, y);
                if (isEnabledBlue((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    blue++;
                }
            }
        }
        return blue;
    }

    static boolean isEnabledBlue(int red, int green, int blue) {
        return blue >= 170 && blue >= red + 45 && blue >= green + 25 && red < 180;
    }
}
