package dev.frostguard.tasks.economy;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * The 1-day Bank deposit shows an orange Unlock button until the account has
 * unlocked it. Unlock leads to a purchase offer, so it is only ever observed.
 */
final class BankLockedDeposit {

    static final AreaData UNLOCK_BUTTON = AreaData.of(80, 835, 295, 890);
    static final AreaData UNLOCK_LABEL = AreaData.of(90, 840, 290, 880);
    /** Saved locked frames have about 9,000 orange pixels in the button. */
    static final int MIN_ORANGE_PIXELS = 5000;
    static final int FALLBACK_DAYS = 7;
    /** OCR can read the lowercase l as i or 1; "Uniock" was seen with the Linux Tesseract build. */
    private static final Pattern UNLOCK_TEXT = Pattern.compile("un[li1]ock");

    private BankLockedDeposit() {
    }

    static boolean isLocked(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        BufferedImage image;
        try {
            image = ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException unusableFrame) {
            return false;
        }
        if (orangePixels(image) < MIN_ORANGE_PIXELS) {
            return false;
        }
        try {
            return isUnlockLabel(OcrEngine.recognizeText(frame, UNLOCK_LABEL.topLeft(), UNLOCK_LABEL.bottomRight(),
                    CommonOCRSettings.BUTTON_LABEL_SETTINGS));
        } catch (OcrException failure) {
            return false;
        }
    }

    static boolean isUnlockLabel(String text) {
        return text != null && UNLOCK_TEXT.matcher(text.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]", "")).find();
    }

    static int orangePixels(BufferedImage image) {
        int x1 = Math.min(UNLOCK_BUTTON.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(UNLOCK_BUTTON.bottomRight().getY(), image.getHeight());
        int orange = 0;
        for (int y = UNLOCK_BUTTON.topLeft().getY(); y < y1; y++) {
            for (int x = UNLOCK_BUTTON.topLeft().getX(); x < x1; x++) {
                int rgb = image.getRGB(x, y);
                int red = (rgb >> 16) & 0xff;
                int green = (rgb >> 8) & 0xff;
                int blue = rgb & 0xff;
                if (red > 220 && green > 120 && green < 210 && blue < 80) {
                    orange++;
                }
            }
        }
        return orange;
    }
}
