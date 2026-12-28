package dev.frostguard.tasks.alliance;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.function.IntPredicate;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Reads an Alliance Shop card price from the digits beside the coin icon.
 *
 * <p>The grid sits about 13 px lower when a tab has no fourth row, and the coin
 * icon moves right as the price gets shorter, so both the price strip and the
 * digits are located on each frame.
 */
final class AllianceShopPriceReader {

    /** Price strip top on the reference grid, relative to the card origin. */
    static final int REFERENCE_STRIP_TOP = 212;
    /** Each lower row sits about 1.5 px above the reference pitch. */
    private static final int ROW_DRIFT = 3;
    private static final int STRIP_SEARCH_FROM = 190;
    private static final int STRIP_SEARCH_TO = 250;
    private static final int STRIP_LEFT = 25;
    private static final int STRIP_RIGHT = 200;
    private static final int MIN_STRIP_ROW_PIXELS = 60;

    private static final int DIGIT_TOP = 12;
    private static final int DIGIT_BOTTOM = 39;
    private static final int COMMA_BOTTOM = 43;
    private static final int DIGIT_LEFT = 30;
    private static final int DIGIT_RIGHT = 205;
    private static final int MIN_DIGIT_PIXELS = 150;
    private static final int DENSE_COLUMN = 6;
    // Digit gaps, commas included, measured at most 11 px; the coin icon is over 40 px away.
    private static final int MAX_DIGIT_GAP = 16;
    private static final int LEADING_STROKE = 6;
    private static final int PADDING = 4;
    // Measured spans: 58-71 px for three digits, 79-99 for four, 101-122 for five, 130-134 for six.
    private static final int DIGIT_ADVANCE = 21;
    private static final int COMMA_ADVANCE = 7;
    private static final int WIDTH_TOLERANCE = 16;

    private static final Color SLATE = new Color(71, 81, 119);
    private static final Color RED = new Color(244, 59, 59);
    private static final IntPredicate IS_SLATE = PixelStats.near(SLATE, 20);
    private static final IntPredicate IS_RED = rgb -> {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red > 215 && green < 100 && blue < 100;
    };
    private static final IntPredicate IS_STRIP = rgb -> {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red >= 215 && red <= 245 && green >= 240 && blue >= 245;
    };

    private static final OcrSettingsData SLATE_DIGITS = digits(SLATE);
    private static final OcrSettingsData RED_DIGITS = digits(RED);
    private static final Pattern PRICE = Pattern.compile("\\d{1,3}(,?\\d{3})*");

    /** Price digits located on one card. */
    record Digits(AreaData area, boolean red) {
    }

    private AllianceShopPriceReader() {
    }

    static Integer read(RawImageData frame, AreaData card) {
        if (frame == null) {
            return null;
        }
        BufferedImage image;
        try {
            image = ImageConverter.toBufferedImage(frame);
        } catch (RuntimeException unusableFrame) {
            return null;
        }
        Digits digits = locate(image, card);
        if (digits == null) {
            return null;
        }
        try {
            String text = OcrEngine.recognizeText(frame, digits.area().topLeft(), digits.area().bottomRight(),
                    digits.red() ? RED_DIGITS : SLATE_DIGITS);
            Integer price = parse(text);
            int width = digits.area().bottomRight().getX() - digits.area().topLeft().getX();
            return price != null && fitsWidth(price, width) ? price : null;
        } catch (OcrException failure) {
            return null;
        }
    }

    /** Returns the first plausible price read twice in a row, or null after {@code attempts} reads. */
    static Integer agreed(PriceSource reader, int attempts, IntPredicate plausible) {
        Integer previous = null;
        for (int attempt = 0; attempt < attempts; attempt++) {
            Integer price = reader.read(attempt);
            if (price == null || !plausible.test(price)) {
                previous = null;
                continue;
            }
            if (price.equals(previous)) {
                return price;
            }
            previous = price;
        }
        return null;
    }

    interface PriceSource {
        Integer read(int attempt);
    }

    static int gridShift(RawImageData frame, boolean expertUnlocked) {
        if (frame == null) {
            return 0;
        }
        try {
            return gridShift(ImageConverter.toBufferedImage(frame), expertUnlocked);
        } catch (RuntimeException unusableFrame) {
            return 0;
        }
    }

    /** Vertical offset of the visible grid from the reference layout, or 0 when no price strip is found. */
    static int gridShift(BufferedImage image, boolean expertUnlocked) {
        for (int card = 1; card <= AllianceShopCardLocator.VISIBLE_CARDS; card++) {
            AreaData area = AllianceShopCardLocator.itemArea(card, expertUnlocked);
            Integer top = stripTop(image, area);
            if (top != null) {
                int row = (card - 1) / 3;
                return top - area.topLeft().getY() - REFERENCE_STRIP_TOP + row * ROW_DRIFT / 2;
            }
        }
        return 0;
    }

    static Digits locate(BufferedImage image, AreaData card) {
        Integer top = stripTop(image, card);
        if (top == null) {
            return null;
        }
        int left = card.topLeft().getX();
        AreaData band = AreaData.of(left + DIGIT_LEFT, top + DIGIT_TOP, left + DIGIT_RIGHT, top + DIGIT_BOTTOM);
        int slate = PixelStats.count(image, band, IS_SLATE);
        int redPixels = PixelStats.count(image, band, IS_RED);
        if (Math.max(slate, redPixels) < MIN_DIGIT_PIXELS) {
            return null;
        }
        boolean red = redPixels > slate;
        IntPredicate ink = red ? IS_RED : IS_SLATE;

        int width = DIGIT_RIGHT - DIGIT_LEFT;
        int[] columns = new int[width];
        for (int x = 0; x < width; x++) {
            for (int y = top + DIGIT_TOP; y < top + COMMA_BOTTOM; y++) {
                if (ink.test(image.getRGB(left + DIGIT_LEFT + x, y))) {
                    columns[x]++;
                }
            }
        }
        int last = width - 1;
        while (last >= 0 && columns[last] < DENSE_COLUMN) {
            last--;
        }
        if (last < 0) {
            return null;
        }
        // Walk left from the final digit; the coin icon only has sparse matching pixels.
        int first = last;
        for (int x = last - 1; x >= 0 && first - x <= MAX_DIGIT_GAP; x--) {
            if (columns[x] >= DENSE_COLUMN) {
                first = x;
            }
        }
        int limit = Math.max(0, first - LEADING_STROKE);
        while (first > limit && columns[first - 1] >= 2) {
            first--;
        }
        int x1 = Math.max(0, left + DIGIT_LEFT + first - PADDING);
        int x2 = Math.min(image.getWidth() - 1, left + DIGIT_LEFT + last + 1 + PADDING);
        AreaData area = AreaData.of(x1, top + DIGIT_TOP - PADDING, x2, top + DIGIT_BOTTOM + PADDING + 2);
        return new Digits(area, red);
    }

    static Integer parse(String text) {
        if (text == null) {
            return null;
        }
        String compact = text.replaceAll("\\s", "");
        if (!PRICE.matcher(compact).matches()) {
            return null;
        }
        String digits = compact.replace(",", "");
        return digits.length() > 7 ? null : Integer.valueOf(digits);
    }

    /** Rejects a reading that dropped or added a digit compared with the measured digit span. */
    static boolean fitsWidth(int price, int width) {
        int digits = String.valueOf(price).length();
        int expected = digits * DIGIT_ADVANCE + (digits - 1) / 3 * COMMA_ADVANCE;
        return Math.abs(width - expected) <= WIDTH_TOLERANCE;
    }

    private static Integer stripTop(BufferedImage image, AreaData card) {
        int left = card.topLeft().getX();
        int origin = card.topLeft().getY();
        if (left + DIGIT_RIGHT >= image.getWidth() || origin + STRIP_SEARCH_TO + DIGIT_BOTTOM + 10 >= image.getHeight()) {
            return null;
        }
        for (int y = origin + STRIP_SEARCH_FROM; y <= origin + STRIP_SEARCH_TO; y++) {
            int count = 0;
            for (int x = left + STRIP_LEFT; x < left + STRIP_RIGHT; x++) {
                if (IS_STRIP.test(image.getRGB(x, y))) {
                    count++;
                }
            }
            if (count > MIN_STRIP_ROW_PIXELS) {
                return y;
            }
        }
        return null;
    }

    private static OcrSettingsData digits(Color color) {
        return OcrSettingsData.builder()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .allowedGlyphs("0123456789,")
                .isolateForeground(true)
                .targetColor(color)
                .build();
    }
}
