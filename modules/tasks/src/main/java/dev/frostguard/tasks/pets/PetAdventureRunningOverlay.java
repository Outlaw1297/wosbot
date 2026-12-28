package dev.frostguard.tasks.pets;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Confirms the running treasure-spot overlay when a large pet stands behind the
 * "In Adventure" subtitle and lowers the template score.
 */
final class PetAdventureRunningOverlay {

    private static final AreaData SUBTITLE = AreaData.of(270, 300, 450, 340);
    private static final AreaData COUNTDOWN_BAR = AreaData.of(125, 560, 595, 585);
    private static final AreaData COUNTDOWN = AreaData.of(280, 556, 440, 588);
    /** Freshly started overlays fill about 9,300 pixels of the bar. */
    static final int MIN_BAR_PIXELS = 5000;
    private static final Pattern CLOCK = Pattern.compile("\\d{2}:[0-5]\\d:[0-5]\\d");

    private PetAdventureRunningOverlay() {
    }

    static boolean isRunning(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        if (isSubtitle(read(frame, SUBTITLE, LeftMenuTextSettings.WHITE_SETTINGS))) {
            return true;
        }
        BufferedImage image;
        try {
            image = ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException unusableFrame) {
            return false;
        }
        return hasCountdownBar(image) && isCountdown(read(frame, COUNTDOWN, LeftMenuTextSettings.WHITE_DURATION));
    }

    static boolean isSubtitle(String text) {
        return text != null && text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").contains("inadventure");
    }

    static boolean hasCountdownBar(BufferedImage image) {
        return PixelStats.count(image, COUNTDOWN_BAR, rgb -> {
            int red = (rgb >> 16) & 0xff;
            int green = (rgb >> 8) & 0xff;
            int blue = rgb & 0xff;
            return red > 220 && green > 150 && green < 220 && blue < 100;
        }) >= MIN_BAR_PIXELS;
    }

    static boolean isCountdown(String text) {
        return text != null && CLOCK.matcher(text.trim()).matches();
    }

    private static String read(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
        } catch (OcrException failure) {
            return "";
        }
    }
}
