package dev.frostguard.tasks.combat.squads;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.combat.squads.TroopPool.Row;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.ImageRegionStability;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Reads one frame of the Squads page (Chief Profile, Troops, Squads), its hero list or its save window. Reads only,
 * never taps. Positions were measured on 720x1280 frames of four accounts on 2026-12-29.
 */
final class SquadScreen {

    enum Page { PROFILE, TROOPS, SQUADS, HEROES, SAVE, OTHER }

    /** @param selected troops in the squad, out of the {@code capacity} its heroes allow */
    record Size(int selected, int capacity) {
    }

    /** @param countField takes the typed number */
    record VisibleRow(Row row, AreaData countField) {
    }

    /** @param stars star points, six per star */
    record HeroCard(AreaData box, int stars, Portrait portrait) {
    }

    @FunctionalInterface
    interface TextSource {
        /** Returns an empty text when nothing could be read. */
        String read(RawImageData frame, AreaData area, OcrSettingsData settings);
    }

    private static final AreaData HERO_LIST = AreaData.of(64, 588, 656, 922);
    private static final AreaData TROOP_LIST = AreaData.of(10, 570, 710, 1048);

    private static final AreaData PAGE_TITLE = AreaData.of(75, 10, 225, 70);
    private static final AreaData LONG_TITLE = AreaData.of(75, 15, 370, 66);
    private static final AreaData HEROES_TITLE = AreaData.of(245, 125, 475, 180);
    /** The window is taller for accounts that can save a troop ratio, which moves everything in it. */
    private static final AreaData SAVE_TITLE = AreaData.of(220, 260, 500, 395);
    private static final double TITLE_MATCH = 90;

    /** The icon left of the number ends at x=81 and the digits start at x=87. Its edge was read as a "1". */
    private static final AreaData SIZE = AreaData.of(84, 178, 330, 212);
    /** The whole run of digits is taken, so that a dropped comma cannot cut a number short. */
    private static final Pattern SIZE_TEXT = Pattern.compile("(?<![\\d,/])(\\d[\\d,]*)/(\\d[\\d,]*)(?![\\d,/])");
    private static final Pattern AVAILABLE_TEXT = Pattern.compile("(?:^|/)(\\d[\\d,]*)$");
    private static final int MAX_DIGITS = 8;
    private static final int MIN_CAPACITY = 1_000;
    private static final OcrSettingsData WHITE_NUMBERS = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(true).targetColor(java.awt.Color.WHITE).allowedGlyphs("0123456789,/").build();
    private static final OcrSettingsData NUMBERS = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .allowedGlyphs("0123456789,/").build();
    private static final OcrSettingsData LINE = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE).build();

    /** Every troop row has a blue minus button, which is easier to find than the row itself. */
    private static final int MINUS_X = 172;
    private static final int MINUS_HEIGHT = 45;
    private static final int COUNT_ABOVE_MINUS = 58;

    private static final int[] CARD_COLUMNS = {86, 230, 374, 518};
    private static final int CARD_SIZE = 110;
    private static final int CARD_BORDER_ROWS = 4;
    private static final double[] STAR_CENTRES_X = {16.6, 36.1, 55.5, 75.0, 94.4};
    private static final double STAR_CENTRE_Y = 91.8;
    private static final int STAR_RADIUS = 10;
    private static final int POINTS_PER_STAR = 6;
    /** A lit point has 10 to 16 bright pixels, a dark one at most 2. */
    private static final int LIT_POINT_PIXELS = 6;
    /** The right hero scores 98 or more, any other at most 64. */
    private static final double HERO_MATCH = 80;

    /** A chosen card has blinking blue brackets around its corners, at least 36 such pixels, otherwise none. */
    private static final int MIN_BRACKET_PIXELS = 10;
    private static final int BRACKET_WIDTH = 9;
    private static final IntPredicate BRACKET = rgb -> blue(rgb) > 215 && green(rgb) > 140 && red(rgb) < 110;

    private static final AreaData SQUAD_HEROES = AreaData.of(90, 250, 640, 515);
    /** Two frames of one squad three days apart differ in 4% of the pixels, two different squads in 55%. */
    private static final double SAME_SQUAD_DIFFERENCE = 0.15;
    private static final AreaData NUMBER_BOX = AreaData.of(290, 1175, 330, 1265);

    private static final int[] PLACE_X = {172, 360, 548};
    private static final int BUTTON_X = 410;
    private static final int BUTTON_Y = 1003;
    private static final PointData SAVE_BUTTON_EDGE = new PointData(440, 1240);

    private static final int FIRST_TILE_X = 97;
    private static final double TILE_STEP = 78.7;
    private static final int TILE_BELOW_TITLE = 163;
    private static final int CONFIRM_X = 240;
    private static final int RATIO_TICK_ABOVE_CONFIRM = 157;
    private static final int RATIO_TO_QUANTITY = 62;

    private static final IntPredicate BLUE = rgb -> blue(rgb) > 200 && red(rgb) < 130 && green(rgb) > 110
            && green(rgb) < 200;
    private static final IntPredicate ORANGE = rgb -> red(rgb) > 225 && green(rgb) > 70 && blue(rgb) < 100;
    private static final IntPredicate STAR = rgb -> blue(rgb) > 190 && green(rgb) > 170 && red(rgb) < 120;
    private static final IntPredicate WHITE = rgb -> red(rgb) > 240 && green(rgb) > 240 && blue(rgb) > 240;
    private static final IntPredicate TICK = rgb -> green(rgb) > 180 && red(rgb) < 160 && blue(rgb) < 120;

    private final RawImageData frame;
    private final BufferedImage image;
    private final TextSource text;

    SquadScreen(RawImageData frame, TextSource text) {
        this.frame = frame;
        this.image = ImageConverter.toBufferedImage(frame);
        this.text = text;
    }

    Page page() {
        if (find(TemplatesEnum.SQUAD_SAVE_TITLE, SAVE_TITLE, TITLE_MATCH).isFound()) {
            return Page.SAVE;
        }
        if (find(TemplatesEnum.SQUAD_PICKER_TITLE, HEROES_TITLE, TITLE_MATCH).isFound()) {
            return Page.HEROES;
        }
        if (find(TemplatesEnum.SQUAD_PAGE_TITLE, PAGE_TITLE, TITLE_MATCH).isFound()) {
            return Page.SQUADS;
        }
        String title = text.read(frame, LONG_TITLE, LINE);
        return title.contains("Troops") ? Page.TROOPS : title.contains("Profile") ? Page.PROFILE : Page.OTHER;
    }

    Optional<Size> size() {
        Optional<Size> size = parseSize(text.read(frame, SIZE, WHITE_NUMBERS));
        return size.isPresent() ? size : parseSize(text.read(frame, SIZE, NUMBERS));
    }

    static Optional<Size> parseSize(String read) {
        Matcher matcher = SIZE_TEXT.matcher(read.replace(" ", "").replaceFirst("^,+", ""));
        if (!matcher.find()) {
            return Optional.empty();
        }
        int selected = number(matcher.group(1));
        int capacity = number(matcher.group(2));
        return selected < 0 || capacity < MIN_CAPACITY || selected > capacity
                ? Optional.empty() : Optional.of(new Size(selected, capacity));
    }

    /** Empty when the count is unreadable. */
    static Optional<Integer> parseAvailable(String read) {
        Matcher matcher = AVAILABLE_TEXT.matcher(read.replace(" ", ""));
        int available = matcher.find() ? number(matcher.group(1)) : -1;
        return available < 0 ? Optional.empty() : Optional.of(available);
    }

    /** Only rows that are fully visible and fully readable. */
    List<VisibleRow> troopRows() {
        List<VisibleRow> rows = new ArrayList<>();
        for (int top : runs(MINUS_X, TROOP_LIST.topLeft().getY(), TROOP_LIST.bottomRight().getY(), MINUS_HEIGHT - 2)) {
            int y = top + MINUS_HEIGHT / 2 - COUNT_ABOVE_MINUS;
            String name = text.read(frame, AreaData.of(156, y - 22, 408, y + 22), LINE).strip();
            Optional<Integer> available = parseAvailable(
                    text.read(frame, AreaData.of(538, y - 20, 702, y + 20), NUMBERS));
            Optional<TroopClass> troopClass = TroopClass.ofTroop(name);
            if (troopClass.isPresent() && available.isPresent()) {
                rows.add(new VisibleRow(new Row(name, troopClass.get(), available.get()),
                        AreaData.of(440, y - 8, 510, y + 8)));
            }
        }
        return rows;
    }

    /** Fully visible cards of the hero list, row by row. */
    List<HeroCard> heroCards() {
        List<HeroCard> cards = new ArrayList<>();
        for (int top : cardRows()) {
            for (int left : CARD_COLUMNS) {
                Portrait portrait = Portrait.of(image, left, top);
                if (!portrait.isBlank()) {
                    cards.add(new HeroCard(AreaData.of(left, top, left + CARD_SIZE, top + CARD_SIZE),
                            stars(left, top), portrait));
                }
            }
        }
        return cards;
    }

    /**
     * Whether the hero list has not moved since the other frame. The blinking brackets of a chosen card change up to
     * 1% of the picture, so a plain picture comparison is not reliable here.
     */
    boolean hasSameCards(SquadScreen other) {
        List<HeroCard> cards = heroCards();
        List<HeroCard> before = other.heroCards();
        if (cards.isEmpty() || cards.size() != before.size()) {
            return false;
        }
        for (int index = 0; index < cards.size(); index++) {
            PointData corner = cards.get(index).box().topLeft();
            PointData cornerBefore = before.get(index).box().topLeft();
            if (corner.getX() != cornerBefore.getX() || corner.getY() != cornerBefore.getY()
                    || !cards.get(index).portrait().isSameHero(before.get(index).portrait())) {
                return false;
            }
        }
        return true;
    }

    /** The troop list has nothing that moves by itself. */
    boolean hasSameTroopList(SquadScreen other) {
        return ImageRegionStability.unchanged(other.frame, frame, TROOP_LIST);
    }

    Optional<HeroCard> heroCard(BearHero hero) {
        ImageSearchResultData match = find(hero.portrait(), HERO_LIST, HERO_MATCH);
        return !match.isFound() ? Optional.empty()
                : heroCards().stream().filter(card -> contains(card.box(), match.getPoint())).findFirst();
    }

    /** The white border under a card spans it, so its last pixel row marks the card's bottom. */
    private List<Integer> cardRows() {
        List<Integer> rows = new ArrayList<>();
        int border = 0;
        for (int y = HERO_LIST.topLeft().getY(); y <= HERO_LIST.bottomRight().getY() + 1; y++) {
            if (isBorder(y)) {
                border++;
            } else {
                int top = y - CARD_SIZE;
                if (border >= CARD_BORDER_ROWS && top >= HERO_LIST.topLeft().getY()) {
                    rows.add(top);
                }
                border = 0;
            }
        }
        return rows;
    }

    private boolean isBorder(int y) {
        AreaData firstCard = AreaData.of(CARD_COLUMNS[0] + 12, y, CARD_COLUMNS[0] + 99, y);
        return PixelStats.count(image, firstCard, WHITE) > 75;
    }

    /** Each star has six points that light up one by one. */
    private int stars(int left, int top) {
        int lit = 0;
        for (double offset : STAR_CENTRES_X) {
            double centreX = left + offset;
            double centreY = top + STAR_CENTRE_Y;
            int[] pixels = new int[POINTS_PER_STAR];
            for (int y = (int) centreY - STAR_RADIUS; y <= centreY + STAR_RADIUS; y++) {
                for (int x = (int) centreX - STAR_RADIUS; x <= centreX + STAR_RADIUS; x++) {
                    double dx = x - centreX;
                    double dy = y - centreY;
                    if (dx * dx + dy * dy <= STAR_RADIUS * STAR_RADIUS && STAR.test(image.getRGB(x, y))) {
                        double clockwiseFromTop = Math.toDegrees(Math.atan2(dx, -dy));
                        pixels[(int) ((clockwiseFromTop + 390) % 360) / 60]++;
                    }
                }
            }
            for (int point : pixels) {
                lit += point >= LIT_POINT_PIXELS ? 1 : 0;
            }
        }
        return lit;
    }

    /** An empty place in the hero window is plain pale blue. */
    boolean hasHero(int place) {
        AreaData lowerPart = AreaData.of(PLACE_X[place] - 4, 466, PLACE_X[place] + 4, 474);
        return PixelStats.count(image, lowerPart, rgb -> red(rgb) > 170 && red(rgb) < 205 && green(rgb) > 195
                && blue(rgb) > 208) < 40;
    }

    boolean isChosen(HeroCard card) {
        PointData topLeft = card.box().topLeft();
        PointData bottomRight = card.box().bottomRight();
        int pixels = 0;
        for (int x : new int[] {topLeft.getX() - BRACKET_WIDTH, bottomRight.getX()}) {
            for (int y : new int[] {topLeft.getY() - BRACKET_WIDTH, bottomRight.getY()}) {
                pixels += PixelStats.count(image,
                        AreaData.of(x, y, x + BRACKET_WIDTH - 1, y + BRACKET_WIDTH - 1), BRACKET);
            }
        }
        return pixels >= MIN_BRACKET_PIXELS;
    }

    /** Whether the Squads page shows the same three heroes as in the other frame. */
    boolean hasSameHeroes(SquadScreen other) {
        int changed = 0;
        int total = 0;
        for (int y = SQUAD_HEROES.topLeft().getY(); y < SQUAD_HEROES.bottomRight().getY(); y++) {
            for (int x = SQUAD_HEROES.topLeft().getX(); x < SQUAD_HEROES.bottomRight().getX(); x++) {
                int rgb = image.getRGB(x, y);
                int before = other.image.getRGB(x, y);
                boolean differs = Math.abs(red(rgb) - red(before)) > 12 || Math.abs(green(rgb) - green(before)) > 12
                        || Math.abs(blue(rgb) - blue(before)) > 12;
                changed += differs ? 1 : 0;
                total++;
            }
        }
        return changed < SAME_SQUAD_DIFFERENCE * total;
    }

    /** Tapping a troop count opens a white box for the number at the bottom. */
    boolean isNumberBoxOpen() {
        int area = (NUMBER_BOX.bottomRight().getX() - NUMBER_BOX.topLeft().getX())
                * (NUMBER_BOX.bottomRight().getY() - NUMBER_BOX.topLeft().getY());
        return PixelStats.count(image, NUMBER_BOX, WHITE) > area * 9 / 10;
    }

    boolean canAssign() {
        return BLUE.test(image.getRGB(BUTTON_X, BUTTON_Y));
    }

    boolean canRemove() {
        return ORANGE.test(image.getRGB(BUTTON_X, BUTTON_Y));
    }

    /** The Save button is grey for a squad without troops. */
    boolean canSave() {
        return BLUE.test(image.getRGB(SAVE_BUTTON_EDGE.getX(), SAVE_BUTTON_EDGE.getY()));
    }

    /** The tile of a formation in the save window. */
    Optional<AreaData> formationTile(int formation) {
        ImageSearchResultData title = find(TemplatesEnum.SQUAD_SAVE_TITLE, SAVE_TITLE, TITLE_MATCH);
        if (!title.isFound()) {
            return Optional.empty();
        }
        int x = (int) Math.round(FIRST_TILE_X + TILE_STEP * (formation - 1));
        int y = title.getMatchedArea().topLeft().getY() + TILE_BELOW_TITLE;
        return Optional.of(AreaData.of(x - 22, y - 16, x + 22, y + 16));
    }

    /** A name of three letters covers most of the orange tile. Other tiles have no orange at all. */
    boolean isFormationChosen(int formation) {
        return formationTile(formation).map(tile -> PixelStats.count(image, tile,
                rgb -> red(rgb) > 225 && green(rgb) > 150 && green(rgb) < 215 && blue(rgb) < 110) > 80).orElse(false);
    }

    /** The Confirm button turns blue once a formation is chosen. */
    Optional<AreaData> confirmButton() {
        return runs(CONFIRM_X, 780, 1010, 60).stream().findFirst()
                .map(top -> AreaData.of(270, top + 20, 450, top + 56));
    }

    /** The box to tap when the window would save a troop ratio instead of the troop numbers. */
    Optional<AreaData> quantityBoxToTick() {
        return confirmButton().map(confirm -> confirm.topLeft().getY() + 17 - RATIO_TICK_ABOVE_CONFIRM)
                .filter(y -> PixelStats.count(image, AreaData.of(82, y - 18, 120, y + 18), TICK) > 60)
                .map(y -> AreaData.of(88, y - RATIO_TO_QUANTITY - 8, 112, y - RATIO_TO_QUANTITY + 8));
    }

    /** Tops of the blue stretches in one pixel column that are at least {@code height} pixels long. */
    private List<Integer> runs(int x, int from, int to, int height) {
        List<Integer> tops = new ArrayList<>();
        int length = 0;
        for (int y = from; y <= to; y++) {
            if (y < to && BLUE.test(image.getRGB(x, y))) {
                length++;
            } else {
                if (length >= height) {
                    tops.add(y - length);
                }
                length = 0;
            }
        }
        return tops;
    }

    private ImageSearchResultData find(TemplatesEnum template, AreaData area, double match) {
        return OpenCvPatternLocator.locatePattern(frame, template.imagePath(), area.topLeft(), area.bottomRight(), match);
    }

    private static boolean contains(AreaData box, PointData point) {
        return point.getX() >= box.topLeft().getX() && point.getX() <= box.bottomRight().getX()
                && point.getY() >= box.topLeft().getY() && point.getY() <= box.bottomRight().getY();
    }

    /**
     * The reader sometimes drops a comma ("116545/116,545" on 2026-12-30). A comma that is there must
     * still sit between thousands, which exposes a lost or extra digit. Returns -1 for anything else.
     */
    private static int number(String shown) {
        String digits = shown.replace(",", "");
        if (digits.isEmpty() || digits.length() > MAX_DIGITS || (digits.length() > 1 && digits.charAt(0) == '0')) {
            return -1;
        }
        int after = 0;
        for (int index = shown.length() - 1; index >= 0; index--) {
            if (shown.charAt(index) != ',') {
                after++;
            } else if (after == 0 || after % 3 != 0 || shown.charAt(index - 1) == ',') {
                return -1;
            }
        }
        return Integer.parseInt(digits);
    }

    private static int red(int rgb) {
        return (rgb >> 16) & 0xFF;
    }

    private static int green(int rgb) {
        return (rgb >> 8) & 0xFF;
    }

    private static int blue(int rgb) {
        return rgb & 0xFF;
    }
}
