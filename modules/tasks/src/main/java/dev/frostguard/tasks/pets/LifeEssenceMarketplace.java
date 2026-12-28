package dev.frostguard.tasks.pets;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.Locale;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Marketplace reopens on the sub-tab the player used last, so it can show the
 * Mark of Revival Shop, which has no weekly refresh banner and no free scroll. The
 * selected sub-tab pill is light blue (about RGB 140,196,255) and the other one dark
 * navy (about 11,42,77) on both 2026-12-18 frames. The sample sits at the left end of
 * the Life Essence Shop pill, before its label, so text never enters it.
 *
 * <p>Accounts without the Mark of Revival Shop have no sub-tab row. Their refresh
 * banner, a flat blue strip of about RGB 0,133,246, fills that same row instead.
 */
final class LifeEssenceMarketplace {

    enum Layout {
        /** No sub-tab row; the refresh banner sits directly under the Marketplace tab. */
        SINGLE_SHOP(AreaData.of(120, 213, 600, 263)),
        /** The Life Essence Shop sub-tab is selected and the banner sits below the row. */
        LIFE_ESSENCE_SHOP(AreaData.of(120, 290, 600, 340)),
        /** The Marketplace tab is open, but another sub-tab is showing. */
        OTHER_SUB_TAB(null),
        UNKNOWN(null);

        private final AreaData refreshArea;

        Layout(AreaData refreshArea) {
            this.refreshArea = refreshArea;
        }

        AreaData refreshArea() {
            return refreshArea;
        }

        boolean sellsLifeEssence() {
            return refreshArea != null;
        }
    }

    record RefreshBanner(String label, String countdown) {
        /** True when the banner reads as a refresh and counts down to the next Monday reset. */
        boolean countsToWeeklyReset(ZonedDateTime now) {
            if (label == null || !label.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").contains("refresh")) {
                return false;
            }
            Duration remaining = LifeEssenceMarketplace.countdown(countdown);
            if (remaining == null) {
                return false;
            }
            ZonedDateTime utc = now.withZoneSameInstant(ZoneOffset.UTC);
            Duration untilReset = Duration.between(utc.toLocalDateTime(), LifeEssenceRoutine.nextMondayReset(utc));
            return remaining.minus(untilReset).abs().compareTo(RESET_TOLERANCE) <= 0;
        }
    }

    static final PointData LIFE_ESSENCE_SHOP_TAB = new PointData(200, 240);
    static final AreaData LIFE_ESSENCE_SHOP_SAMPLE = AreaData.of(52, 222, 88, 258);
    /** 1296 sample pixels: all of them are selected fill on the selected frame, none on the other. */
    static final int MIN_SELECTED_PIXELS = 1000;

    private static final AreaData MARKETPLACE_TAB_SAMPLE = AreaData.of(40, 115, 80, 135);
    private static final int MIN_MARKETPLACE_TAB_PIXELS = 700;
    private static final int UPPER_BANNER_SAMPLE_Y = 222;
    private static final int LOWER_BANNER_SAMPLE_Y = 296;
    private static final int MIN_BANNER_PIXELS = 2000;
    private static final int COUNTDOWN_LEFT = 380;
    private static final Duration RESET_TOLERANCE = Duration.ofMinutes(5);
    // OCR reads a leading 1 day as I or l, and sometimes doubles it as 1I.
    private static final Pattern COUNTDOWN =
            Pattern.compile("(?:([1-6Il]|1[Il])d)?(\\d{2}):(\\d{2}):(\\d{2})");

    private LifeEssenceMarketplace() {
    }

    static Layout layout(BufferedImage image) {
        // Snowy city and world views share the selected pill's light blue.
        if (count(image, MARKETPLACE_TAB_SAMPLE, LifeEssenceMarketplace::isActiveTabFill)
                < MIN_MARKETPLACE_TAB_PIXELS) {
            return Layout.UNKNOWN;
        }
        if (bannerAt(image, UPPER_BANNER_SAMPLE_Y)) {
            return Layout.SINGLE_SHOP;
        }
        if (lifeEssenceShopSelected(image) && bannerAt(image, LOWER_BANNER_SAMPLE_Y)) {
            return Layout.LIFE_ESSENCE_SHOP;
        }
        return Layout.OTHER_SUB_TAB;
    }

    private static boolean bannerAt(BufferedImage image, int y) {
        int banner = count(image, AreaData.of(60, y, 96, y + 36), LifeEssenceMarketplace::isBannerFill)
                + count(image, AreaData.of(620, y, 656, y + 36), LifeEssenceMarketplace::isBannerFill);
        return banner >= MIN_BANNER_PIXELS;
    }

    static RefreshBanner readRefreshBanner(RawImageData frame, Layout layout) {
        AreaData area = layout.refreshArea();
        if (frame == null || area == null) {
            return new RefreshBanner("", "");
        }
        String label = ocr(frame, area.topLeft(), area.bottomRight(), CommonOCRSettings.MARKETPLACE_REFRESH_SETTINGS);
        String countdown = ocr(frame, new PointData(COUNTDOWN_LEFT, area.topLeft().getY()), area.bottomRight(),
                LeftMenuTextSettings.WHITE_DAY_DURATION);
        return new RefreshBanner(label, countdown);
    }

    static Duration countdown(String text) {
        if (text == null) {
            return null;
        }
        Matcher match = COUNTDOWN.matcher(text.replaceAll("\\s+", ""));
        if (!match.matches()) {
            return null;
        }
        String dayText = match.group(1);
        int days = dayText == null ? 0 : Character.isDigit(dayText.charAt(0)) ? dayText.charAt(0) - '0' : 1;
        int hours = Integer.parseInt(match.group(2));
        int minutes = Integer.parseInt(match.group(3));
        int seconds = Integer.parseInt(match.group(4));
        if (hours > 23 || minutes > 59 || seconds > 59) {
            return null;
        }
        return Duration.ofDays(days).plusHours(hours).plusMinutes(minutes).plusSeconds(seconds);
    }

    static boolean lifeEssenceShopSelected(BufferedImage image) {
        return selectedPixels(image) >= MIN_SELECTED_PIXELS;
    }

    static int selectedPixels(BufferedImage image) {
        return count(image, LIFE_ESSENCE_SHOP_SAMPLE,
                rgb -> isSelectedFill((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff));
    }

    static boolean isSelectedFill(int red, int green, int blue) {
        return blue > 220 && green > 160 && red > 100;
    }

    private static boolean isBannerFill(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red < 25 && green >= 115 && green <= 150 && blue > 225;
    }

    private static boolean isActiveTabFill(int rgb) {
        return ((rgb >> 16) & 0xff) > 210 && ((rgb >> 8) & 0xff) > 210 && (rgb & 0xff) > 210;
    }

    private static int count(BufferedImage image, AreaData area, IntPredicate matches) {
        if (image == null) {
            return 0;
        }
        int x0 = Math.max(0, area.topLeft().getX());
        int y0 = Math.max(0, area.topLeft().getY());
        int x1 = Math.min(area.bottomRight().getX(), image.getWidth());
        int y1 = Math.min(area.bottomRight().getY(), image.getHeight());
        int found = 0;
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if (matches.test(image.getRGB(x, y))) {
                    found++;
                }
            }
        }
        return found;
    }

    private static String ocr(RawImageData frame, PointData topLeft, PointData bottomRight, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, topLeft, bottomRight, settings);
            return text == null ? "" : text.trim();
        } catch (OcrException failure) {
            return "";
        }
    }
}
