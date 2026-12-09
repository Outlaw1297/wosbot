package dev.frostguard.engine.helper;

import java.awt.image.BufferedImage;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.color.GameColors;

/**
 * Detects the stamina Obtain more dialog from the current/max fraction row.
 * City and World frames have almost no label-white pixels in that box.
 */
final class StaminaDialogPresence {

    /** Open fixture {@code obtain-more-130-of-200.png} has hundreds of white digits. */
    static final int OPEN_WHITE_MIN_PIXELS = 80;

    private StaminaDialogPresence() {
    }

    static boolean looksOpen(BufferedImage frame) {
        return looksOpen(countLabelWhite(frame, CommonGameAreas.STAMINA_OCR_AREA));
    }

    static boolean looksOpen(int labelWhitePixels) {
        return labelWhitePixels >= OPEN_WHITE_MIN_PIXELS;
    }

    static int countLabelWhite(BufferedImage frame, AreaData area) {
        if (frame == null || area == null) {
            return 0;
        }
        int x0 = Math.max(0, area.topLeft().getX());
        int y0 = Math.max(0, area.topLeft().getY());
        int x1 = Math.min(frame.getWidth() - 1, area.bottomRight().getX());
        int y1 = Math.min(frame.getHeight() - 1, area.bottomRight().getY());
        int white = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (GameColors.isLabelWhite(frame.getRGB(x, y))) {
                    white++;
                }
            }
        }
        return white;
    }
}
