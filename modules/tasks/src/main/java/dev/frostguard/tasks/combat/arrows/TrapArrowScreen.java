package dev.frostguard.tasks.combat.arrows;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Reads one frame on the way to the Trap Enhancement window, or the window itself. Reads only, never taps. Positions
 * were measured on 720x1280 frames of three accounts on 2026-12-30.
 */
public final class TrapArrowScreen {

    /**
     * One tab of the Trap Enhancement window.
     *
     * @param trap     the selected tab, 1 or 2
     * @param progress arrows given towards the next level, unused when the trap is full
     * @param arrows   what the account still has
     */
    record Enhancement(int trap, boolean full, int progress, int arrows) {
    }

    @FunctionalInterface
    public interface TextSource {
        /** Returns an empty text when nothing could be read. */
        String read(RawImageData frame, AreaData area, OcrSettingsData settings);
    }

    private record TerritoryRow(AreaData name, AreaData button) {
    }

    /** The columns of the arrow count, and how many separate characters are in them. */
    private record Count(int left, int right, int characters) {
    }

    private record Margin(int left, int vertical, int right) {
    }

    private static final AreaData PAGE_TITLE = AreaData.of(75, 15, 400, 66);
    private static final List<TerritoryRow> TRAP_ROWS = List.of(
            new TerritoryRow(AreaData.of(198, 262, 420, 298), AreaData.of(530, 340, 650, 378)),
            new TerritoryRow(AreaData.of(198, 444, 420, 480), AreaData.of(530, 522, 650, 560)));

    /** The lower half of the window that opens for a tap on a trap. Enable and Dismantle are in it for R4 accounts. */
    private static final AreaData TRAP_BUTTONS = AreaData.of(150, 950, 570, 1110);
    private static final double BUTTON_MATCH = 90;

    private static final AreaData WINDOW_TITLE = AreaData.of(180, 295, 540, 342);
    private static final int TAB_Y = 395;
    private static final int[] TAB_X = {60, 390};
    private static final AreaData PROGRESS = AreaData.of(200, 626, 520, 656);
    private static final Pattern PROGRESS_TEXT = Pattern.compile("(\\d{1,4})/(\\d{2,4})");
    private static final int PROGRESS_Y = 640;
    private static final int[] PROGRESS_ENDS_X = {55, 665};
    /** The arrow's picture and the count next to it, centred on the Contribute button. */
    private static final AreaData ARROWS = AreaData.of(260, 938, 460, 964);
    /** The picture ends 15 pixels before the count. Two digits are at most 5 apart. */
    private static final int GAP_BEFORE_COUNT = 9;
    private static final double DIGIT_PITCH = 13;
    /**
     * OCR confuses these small digits, 54 was read as 34 on 2026-12-30. Enlarged, its mistakes in all pairs of
     * the saved digits had a digit too many or too few, and another margin around the count was read correctly.
     */
    private static final int COUNT_ENLARGEMENT = 4;
    private static final List<Margin> COUNT_MARGINS = List.of(new Margin(10, 2, 14), new Margin(7, 0, 10),
            new Margin(6, 6, 20), new Margin(10, 2, 40));
    /** The game writes the count in red only when there are no arrows. The zero has about 100 red pixels. */
    private static final int MIN_RED_PIXELS = 40;
    private static final Pattern NUMBER_TEXT = Pattern.compile("[1-9]\\d{0,2}(?:,?\\d{3})*");

    private static final AreaData AMOUNT_TITLE = AreaData.of(180, 410, 540, 454);
    private static final AreaData AMOUNT = AreaData.of(526, 684, 634, 724);
    /** Green up to here means that the handle is at the right end. */
    private static final int[] SLIDER_END = {404, 702};

    private static final OcrSettingsData LINE = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE).build();
    private static final OcrSettingsData WHITE_LINE = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(true).targetColor(Color.WHITE).build();
    private static final OcrSettingsData WHITE_NUMBERS = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(true).targetColor(Color.WHITE).allowedGlyphs("0123456789,/").build();
    private static final OcrSettingsData ENLARGED_NUMBER = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_WORD)
            .allowedGlyphs("0123456789,").build();

    private final RawImageData frame;
    private final BufferedImage image;
    private final TextSource text;

    public TrapArrowScreen(RawImageData frame, TextSource text) {
        this.frame = frame;
        this.image = ImageConverter.toBufferedImage(frame);
        this.text = text;
    }

    public boolean isTerritory() {
        return text.read(frame, PAGE_TITLE, LINE).contains("Territory");
    }

    /** The Go button of the first trap that is built. A trap that is not built has another button in that place. */
    public Optional<AreaData> goToTrapButton() {
        return TRAP_ROWS.stream()
                .filter(row -> text.read(frame, row.name(), LINE).contains("Trap")
                        && text.read(frame, row.button(), WHITE_LINE).trim().equals("Go"))
                .map(TerritoryRow::button).findFirst();
    }

    /** The Go button of trap 1 or 2. Empty when that trap is missing or has another control in that place. */
    public Optional<AreaData> goToTrapButton(int trap) {
        if (trap < 1 || trap > TRAP_ROWS.size()) {
            return Optional.empty();
        }
        TerritoryRow row = TRAP_ROWS.get(trap - 1);
        return text.read(frame, row.name(), LINE).contains("Trap")
                && text.read(frame, row.button(), WHITE_LINE).trim().equals("Go")
                ? Optional.of(row.button()) : Optional.empty();
    }

    /** Its place depends on the buttons the account's rank adds, so it is only found by its label. */
    Optional<ImageSearchResultData> enhancementButton() {
        return Optional.of(OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.TRAP_ENHANCEMENT_BUTTON.imagePath(),
                TRAP_BUTTONS.topLeft(), TRAP_BUTTONS.bottomRight(), BUTTON_MATCH))
                .filter(ImageSearchResultData::isFound);
    }

    boolean isEnhancementOpen() {
        return text.read(frame, WINDOW_TITLE, LINE).contains("Enhancement");
    }

    /** Empty unless the tab, the progress and the arrows are all readable. */
    Optional<Enhancement> enhancement() {
        OptionalInt trap = selectedTrap();
        if (trap.isEmpty() || !isEnhancementOpen()) {
            return Optional.empty();
        }
        OptionalInt arrows = arrows();
        if (arrows.isEmpty()) {
            return Optional.empty();
        }
        int owned = arrows.getAsInt();
        Matcher progress = PROGRESS_TEXT.matcher(text.read(frame, PROGRESS, WHITE_NUMBERS).replace(" ", ""));
        if (progress.matches()) {
            return Optional.of(new Enhancement(trap.getAsInt(), false, Integer.parseInt(progress.group(1)), owned));
        }
        // The Contribute button stays blue on a full trap, so only the bar tells.
        return isBarFull() ? Optional.of(new Enhancement(trap.getAsInt(), true, 0, owned)) : Optional.empty();
    }

    /** The arrows selected in the window that opens for Contribute, empty when it is not open or not readable. */
    OptionalInt amount() {
        return isAmountOpen() ? number(AMOUNT) : OptionalInt.empty();
    }

    /**
     * The slider offers everything the game accepts. Its place is clearer than the number beside it: the slanted 7
     * is read as a slash, which stopped a donation of 27 on 2026-12-31, and as other digits without the slash.
     */
    boolean isAllSelected() {
        Color color = new Color(image.getRGB(SLIDER_END[0], SLIDER_END[1]));
        return color.getGreen() > 150 && color.getRed() < 60 && color.getBlue() < 100 && isAmountOpen();
    }

    private boolean isAmountOpen() {
        return text.read(frame, AMOUNT_TITLE, LINE).contains("Contribute");
    }

    private OptionalInt number(AreaData area) {
        return parse(text.read(frame, area, WHITE_NUMBERS).replace(" ", ""));
    }

    private static OptionalInt parse(String number) {
        return NUMBER_TEXT.matcher(number).matches() ? OptionalInt.of(Integer.parseInt(number.replace(",", "")))
                : OptionalInt.empty();
    }

    private OptionalInt arrows() {
        if (isCountRed()) {
            return OptionalInt.of(0);
        }
        Optional<Count> count = findCount();
        return count.isPresent() ? read(count.get()) : OptionalInt.empty();
    }

    private OptionalInt read(Count count) {
        for (Margin margin : COUNT_MARGINS) {
            RawImageData enlarged = ImageConverter.enlarge(image, AreaData.of(count.left() - margin.left(),
                    ARROWS.topLeft().getY() - margin.vertical(), count.right() + margin.right(),
                    ARROWS.bottomRight().getY() + margin.vertical()), COUNT_ENLARGEMENT);
            String number = text.read(enlarged, AreaData.of(0, 0, enlarged.getWidth() - 1, enlarged.getHeight() - 1),
                    ENLARGED_NUMBER).trim();
            if (number.length() == count.characters() && parse(number).isPresent()) {
                return parse(number);
            }
        }
        return OptionalInt.empty();
    }

    private boolean isCountRed() {
        int red = 0;
        for (int y = ARROWS.topLeft().getY(); y <= ARROWS.bottomRight().getY(); y++) {
            for (int x = ARROWS.topLeft().getX(); x <= ARROWS.bottomRight().getX(); x++) {
                Color color = new Color(image.getRGB(x, y));
                if (color.getRed() > 200 && color.getGreen() < 90 && color.getBlue() < 100) {
                    red++;
                }
            }
        }
        return red >= MIN_RED_PIXELS;
    }

    /** The count moves with its length, so it is everything right of the gap after the arrow's picture. */
    private Optional<Count> findCount() {
        int first = -1;
        int last = -1;
        int characters = 0;
        int joined = 0;
        for (int x = ARROWS.bottomRight().getX(); x >= ARROWS.topLeft().getX(); x--) {
            if (hasWhite(x)) {
                last = last < 0 ? x : last;
                joined++;
                first = x;
            } else {
                characters += charactersIn(joined);
                joined = 0;
                if (first - x >= GAP_BEFORE_COUNT) {
                    return Optional.of(new Count(first, last, characters));
                }
            }
        }
        return Optional.empty();
    }

    /** A 4 can touch the next digit, so a wide piece holds more than one. */
    private static int charactersIn(int columns) {
        return columns == 0 ? 0 : Math.max(1, (int) Math.round(columns / DIGIT_PITCH));
    }

    private boolean hasWhite(int x) {
        for (int y = ARROWS.topLeft().getY(); y <= ARROWS.bottomRight().getY(); y++) {
            Color color = new Color(image.getRGB(x, y));
            if (Math.min(color.getRed(), Math.min(color.getGreen(), color.getBlue())) > 225) {
                return true;
            }
        }
        return false;
    }

    private OptionalInt selectedTrap() {
        boolean first = isLight(TAB_X[0]);
        boolean second = isLight(TAB_X[1]);
        return first == second ? OptionalInt.empty() : OptionalInt.of(first ? 1 : 2);
    }

    private boolean isLight(int x) {
        Color color = new Color(image.getRGB(x, TAB_Y));
        return color.getRed() > 180 && color.getBlue() > 210;
    }

    private boolean isBarFull() {
        for (int x : PROGRESS_ENDS_X) {
            Color color = new Color(image.getRGB(x, PROGRESS_Y));
            if (color.getRed() < 230 || color.getGreen() < 100 || color.getGreen() > 180 || color.getBlue() > 90) {
                return false;
            }
        }
        return true;
    }
}
