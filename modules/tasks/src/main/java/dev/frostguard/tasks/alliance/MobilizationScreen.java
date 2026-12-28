package dev.frostguard.tasks.alliance;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Reads the Alliance Mobilization board from one captured frame. */
final class MobilizationScreen {

    enum Side {
        LEFT(160),
        RIGHT(480);

        private final int timerLeft;

        Side(int timerLeft) {
            this.timerLeft = timerLeft;
        }

        static Side of(PointData bonus) {
            return bonus.getX() < 360 ? LEFT : RIGHT;
        }
    }

    record RankingsDisplay(int secondsLeft) {
    }

    static final AreaData RANKINGS_LABEL = AreaData.of(35, 270, 240, 305);
    static final AreaData RANKINGS_TIMER = AreaData.of(235, 270, 360, 305);

    private static final int TIMER_SCAN_TOP = 600;
    private static final int TIMER_SCAN_BOTTOM = 900;
    private static final int TIMER_SCAN_WIDTH = 125;
    private static final int MIN_TIMER_PIXELS = 200;
    private static final int MAX_DAY_SECONDS = 24 * 60 * 60;

    private static final Pattern POINTS = Pattern.compile("\\+\\s*(\\d{1,2},\\d{3}|\\d{2,4})$");
    private static final Pattern COUNTDOWN = Pattern.compile("^(\\d{2}):(\\d{2}):(\\d{2})$");

    private MobilizationScreen() {
    }

    /** Returns the mission points, or -1 when the slot shows no "+N" label. */
    static int points(RawImageData frame, PointData bonus) {
        return parsePoints(read(frame, area(bonus, 100, 155, 240, 195), CommonOCRSettings.PLUS_POINTS_SETTINGS));
    }

    static int parsePoints(String text) {
        if (text == null) {
            return -1;
        }
        Matcher matcher = POINTS.matcher(text.trim());
        if (!matcher.find()) {
            return -1;
        }
        int points = Integer.parseInt(matcher.group(1).replace(",", ""));
        return points > 0 ? points : -1;
    }

    static boolean isOverdue(RawImageData frame, PointData bonus) {
        return isOverdueLabel(read(frame, area(bonus, -10, 155, 240, 195), CommonOCRSettings.BUTTON_LABEL_SETTINGS));
    }

    static boolean isOverdueLabel(String text) {
        return letters(text).contains("overdue");
    }

    /** Returns the end-of-event rankings display, or null while the event is still running. */
    static RankingsDisplay rankingsDisplay(RawImageData frame) {
        if (!isRankingsLabel(read(frame, RANKINGS_LABEL, CommonOCRSettings.BUTTON_LABEL_SETTINGS))) {
            return null;
        }
        return new RankingsDisplay(parseCountdown(read(frame, RANKINGS_TIMER,
                CommonOCRSettings.MARCH_QUEUE_TIMER_SETTINGS)));
    }

    static boolean isRankingsLabel(String text) {
        return letters(text).contains("rankingsdisplay");
    }

    /**
     * Returns the countdown on an empty exclusive slot, or 0 when none is shown. The countdown moves
     * with the expert banner and the Refresh Now button, so it is located by its red digits.
     */
    static int cooldown(RawImageData frame, Side side) {
        BufferedImage image = image(frame);
        if (image == null) {
            return 0;
        }
        AreaData digits = cooldownDigits(image, side);
        if (digits == null) {
            return 0;
        }
        return Math.max(0, parseCountdown(read(frame, digits, CommonOCRSettings.RAW_COUNTDOWN_SETTINGS)));
    }

    static AreaData cooldownDigits(BufferedImage image, Side side) {
        int top = -1;
        int bottom = -1;
        int left = Integer.MAX_VALUE;
        int right = -1;
        int pixels = 0;
        int x1 = side.timerLeft;
        int x2 = Math.min(image.getWidth(), x1 + TIMER_SCAN_WIDTH);
        for (int y = TIMER_SCAN_TOP; y < Math.min(image.getHeight(), TIMER_SCAN_BOTTOM); y++) {
            int rowPixels = 0;
            int rowLeft = Integer.MAX_VALUE;
            int rowRight = -1;
            for (int x = x1; x < x2; x++) {
                if (isTimerRed(image.getRGB(x, y))) {
                    rowPixels++;
                    rowLeft = Math.min(rowLeft, x);
                    rowRight = x;
                }
            }
            if (rowPixels > 2) {
                if (top < 0) {
                    top = y;
                }
                bottom = y;
                left = Math.min(left, rowLeft);
                right = Math.max(right, rowRight);
                pixels += rowPixels;
            }
        }
        int height = bottom - top;
        int width = right - left;
        if (pixels < MIN_TIMER_PIXELS || height < 10 || height > 24 || width < 60) {
            return null;
        }
        if (!isEmptySlotFill(image, left, top - 8, right) || !isEmptySlotFill(image, left, bottom + 8, right)) {
            return null;
        }
        return AreaData.of(left - 6, top - 6, right + 7, bottom + 7);
    }

    static int parseCountdown(String text) {
        if (text == null) {
            return -1;
        }
        Matcher matcher = COUNTDOWN.matcher(text.trim());
        if (!matcher.matches()) {
            return -1;
        }
        int hours = Integer.parseInt(matcher.group(1));
        int minutes = Integer.parseInt(matcher.group(2));
        int seconds = Integer.parseInt(matcher.group(3));
        if (minutes >= 60 || seconds >= 60) {
            return -1;
        }
        int total = hours * 3600 + minutes * 60 + seconds;
        return total > 0 && total < MAX_DAY_SECONDS ? total : -1;
    }

    private static boolean isTimerRed(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red > 120 && red < 200 && green < 50 && blue < 50;
    }

    private static boolean isEmptySlotFill(BufferedImage image, int left, int y, int right) {
        int fill = 0;
        for (int x = left; x <= right; x++) {
            int rgb = image.getRGB(x, y);
            if (Math.abs(((rgb >> 16) & 0xff) - 166) < 14
                    && Math.abs(((rgb >> 8) & 0xff) - 145) < 14
                    && Math.abs((rgb & 0xff) - 105) < 14) {
                fill++;
            }
        }
        return fill * 10 >= (right - left + 1) * 8;
    }

    private static AreaData area(PointData bonus, int x1, int y1, int x2, int y2) {
        return AreaData.of(Math.max(0, bonus.getX() + x1), bonus.getY() + y1,
                Math.min(720, bonus.getX() + x2), Math.min(1280, bonus.getY() + y2));
    }

    private static String read(RawImageData frame, AreaData area, OcrSettingsData settings) {
        if (frame == null) {
            return null;
        }
        try {
            return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
        } catch (OcrException failure) {
            return null;
        }
    }

    private static BufferedImage image(RawImageData frame) {
        if (frame == null) {
            return null;
        }
        try {
            return ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException unusableFrame) {
            return null;
        }
    }

    private static String letters(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
