package dev.frostguard.tasks.heroes;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Recognizes the uncovered Hero Recruitment screen. The Epic panel is orange, so
 * the orange Recruit once button of the rewards overlay cannot tell the two apart.
 */
final class HeroRecruitmentScreen {

    private static final AreaData ADVANCED_STRIP = AreaData.of(350, 775, 700, 800);
    private static final AreaData PANEL_GAP = AreaData.of(350, 908, 700, 930);
    private static final AreaData EPIC_PANEL = AreaData.of(350, 960, 700, 1110);
    private static final AreaData EPIC_STRIP = AreaData.of(340, 1140, 700, 1160);

    private static final IntPredicate PALE_BLUE = PixelStats.near(new Color(0xda, 0xf1, 0xff), 20);
    private static final IntPredicate NAVY = PixelStats.near(new Color(0x1d, 0x3a, 0x5b), 15);
    private static final IntPredicate CREAM = PixelStats.near(new Color(0xff, 0xf8, 0xf2), 20);

    private static final AreaData ADVANCED_TITLE = AreaData.of(25, 610, 300, 720);
    private static final AreaData EPIC_TITLE = AreaData.of(420, 975, 700, 1085);

    private static final Pattern COUNTDOWN = Pattern.compile("(?:(\\d)d)?(\\d{2})(\\d{2})(\\d{2})");

    private HeroRecruitmentScreen() {
    }

    static boolean isVisible(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        BufferedImage image;
        try {
            image = ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException unusableFrame) {
            return false;
        }
        return hasPanelLayout(image) || hasPanelTitles(frame);
    }

    static boolean hasPanelLayout(BufferedImage image) {
        return coverage(image, PANEL_GAP, NAVY) >= 0.8
                && coverage(image, ADVANCED_STRIP, PALE_BLUE) >= 0.7
                && coverage(image, EPIC_STRIP, CREAM) >= 0.7
                && coverage(image, EPIC_PANEL, HeroRecruitmentScreen::isEpicOrange) >= 0.5;
    }

    static boolean hasPanelTitles(RawImageData frame) {
        return letters(frame, ADVANCED_TITLE).contains("advanced")
                && letters(frame, EPIC_TITLE).contains("epic");
    }

    /** Parses a complete {@code [Nd]HHMMSS} Next free countdown, or returns null. */
    static Duration parseCountdown(String text) {
        if (text == null) {
            return null;
        }
        Matcher matcher = COUNTDOWN.matcher(text.replaceAll("\\s+", ""));
        if (!matcher.matches()) {
            return null;
        }
        int days = matcher.group(1) == null ? 0 : Integer.parseInt(matcher.group(1));
        int hours = Integer.parseInt(matcher.group(2));
        int minutes = Integer.parseInt(matcher.group(3));
        int seconds = Integer.parseInt(matcher.group(4));
        if (hours > 23 || minutes > 59 || seconds > 59) {
            return null;
        }
        return Duration.ofDays(days).plusHours(hours).plusMinutes(minutes).plusSeconds(seconds);
    }

    private static String letters(RawImageData frame, AreaData area) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(),
                    LeftMenuTextSettings.WHITE_SETTINGS);
            return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        } catch (OcrException failure) {
            return "";
        }
    }

    private static double coverage(BufferedImage image, AreaData area, IntPredicate matcher) {
        int width = area.bottomRight().getX() - area.topLeft().getX() + 1;
        int height = area.bottomRight().getY() - area.topLeft().getY() + 1;
        return PixelStats.count(image, area, matcher) / (double) (width * height);
    }

    private static boolean isEpicOrange(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red > 180 && green > 80 && green < 190 && blue < 120 && red > green + 40;
    }
}
