package dev.frostguard.tasks.alliance;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.IntPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Card;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Confirmed;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Window;
import dev.frostguard.tasks.alliance.ScoutReportReader.TextSource;
import dev.frostguard.vision.convert.ImageConverter;

/** Reads the map, a city card and the scout window from one frame each. Reads only, never taps. */
final class ScoutScreen {

    // A crop can misread one character that a slightly different crop reads well, so several are compared.
    static final List<AreaData> MAP_POSITIONS = List.of(area(222, 1052, 480, 1084), area(215, 1048, 485, 1088));
    static final List<AreaData> CARD_POSITIONS = List.of(area(165, 835, 330, 872), area(160, 831, 335, 876));
    static final List<AreaData> CARD_ALLIANCES = List.of(area(320, 960, 556, 1008), area(330, 965, 560, 1003));
    /** A Domain Bonuses row moves the buttons of a card down by one row. */
    private static final int[] SCOUT_BUTTON_ROWS = {1118, 1178};
    private static final int SCOUT_BUTTON_EDGE_X = 185;
    static final List<AreaData> WINDOW_POSITIONS = List.of(area(205, 494, 450, 538), area(212, 498, 440, 534));
    static final AreaData WINDOW_PRICE = area(400, 538, 560, 574);
    private static final AreaData WINDOW_PRICE_ICON = area(372, 538, 400, 572);
    static final AreaData WINDOW_MESSAGE = area(100, 585, 620, 630);
    static final AreaData SLOTS_WINDOW_TITLE = area(250, 320, 470, 360);

    private static final Pattern POSITION = Pattern.compile("X\\s*:?\\s*(\\d{3,4})\\s*Y\\s*:?\\s*(\\d{3,4})(?!\\d)");
    private static final Pattern SLOTS = Pattern.compile("(\\d)\\s*/\\s*(\\d)");
    private static final Pattern PRICE = Pattern.compile("\\d{1,3}(?:,\\d{3})*");
    static final OcrSettingsData POSITION_TEXT = ScoutReportReader.LINE.toConfigurator()
            .allowedGlyphs("#XY:0123456789 ").build();

    /** The icon has 206 such pixels in every window seen. Gems are blue and coins yellow. */
    private static final int MIN_MEAT_PIXELS = 120;
    private static final IntPredicate MEAT = rgb -> red(rgb) > 150 && red(rgb) - green(rgb) > 50
            && red(rgb) - blue(rgb) > 50;
    private static final int EDGE_WIDTH = 6;
    private static final int EDGE_TOP = 300;
    private static final int EDGE_BOTTOM = 1000;
    private static final int THREAT_REDNESS = 25;

    private final RawImageData frame;
    private final BufferedImage image;
    private final TextSource text;

    ScoutScreen(RawImageData frame, TextSource text) {
        this.frame = frame;
        this.image = ImageConverter.toBufferedImage(frame);
        this.text = text;
    }

    /** Only the bare map shows its position, so this also tells that no card or window is open. */
    boolean isMap() {
        return !positions(MAP_POSITIONS).isEmpty();
    }

    boolean isMapAt(ScoutTarget target) {
        return shows(positions(MAP_POSITIONS), target);
    }

    /** An approaching hostile march makes both screen edges glow red. */
    boolean isUnderThreat() {
        return isRed(0) && isRed(image.getWidth() - EDGE_WIDTH);
    }

    private boolean isRed(int left) {
        long red = 0;
        long green = 0;
        long blue = 0;
        for (int y = EDGE_TOP; y < EDGE_BOTTOM; y++) {
            for (int x = left; x < left + EDGE_WIDTH; x++) {
                int rgb = image.getRGB(x, y);
                red += red(rgb);
                green += green(rgb);
                blue += blue(rgb);
            }
        }
        return red - Math.max(green, blue) > (long) THREAT_REDNESS * EDGE_WIDTH * (EDGE_BOTTOM - EDGE_TOP);
    }

    /** The march list disappears when it is empty, so only a full count such as 5/5 means that nothing is free. */
    boolean hasFreeSlot() {
        Matcher slots = SLOTS.matcher(text.read(frame, CommonGameAreas.MARCH_PANEL_COUNT_ROW,
                CommonOCRSettings.MARCH_PANEL_HEADER_SETTINGS));
        return !slots.find() || !slots.group(1).equals(slots.group(2));
    }

    Card card(ScoutTarget target, String allianceTag) {
        List<ScoutTarget> positions = positions(CARD_POSITIONS);
        if (positions.isEmpty()) {
            return Card.CLOSED;
        }
        if (!shows(positions, target)) {
            return Card.OTHER_POSITION;
        }
        if (CARD_ALLIANCES.stream().map(area -> text.read(frame, area, ScoutReportReader.LINE))
                .noneMatch(alliance -> hasTag(alliance, allianceTag))) {
            return Card.OTHER_ALLIANCE;
        }
        return scoutButton().isPresent() ? Card.SCOUT_READY : Card.SCOUT_INACTIVE;
    }

    /** Tags are case-sensitive: two alliances of one state can differ only in case. */
    static boolean hasTag(String alliance, String tag) {
        Matcher shown = Pattern.compile("^\\W*(\\w{3})[\\])}|/1Il]").matcher(alliance.strip());
        return shown.find() && shown.group(1).equals(tag);
    }

    /** Attack looks the same and takes this place on some cards, so the label has to say Scout. */
    Optional<AreaData> scoutButton() {
        for (int y : SCOUT_BUTTON_ROWS) {
            int edge = image.getRGB(SCOUT_BUTTON_EDGE_X, y);
            boolean orange = red(edge) > 225 && green(edge) > 70 && green(edge) < 140 && blue(edge) < 60;
            if (orange && text.read(frame, area(180, y - 23, 340, y + 22), ScoutReportReader.LINE)
                    .toLowerCase(Locale.ROOT).contains("scout")) {
                return Optional.of(area(200, y - 15, 320, y + 15));
            }
        }
        return Optional.empty();
    }

    Window window(ScoutTarget target) {
        if (shows(positions(WINDOW_POSITIONS), target)) {
            return Window.SCOUT;
        }
        return text.read(frame, WINDOW_MESSAGE, ScoutReportReader.LINE).contains("Shield")
                ? Window.SHIELDED : Window.CLOSED;
    }

    /** The price in meat, or -1 when the icon is not meat or the number cannot be read. */
    int meatPrice() {
        int meat = 0;
        PointData topLeft = WINDOW_PRICE_ICON.topLeft();
        PointData bottomRight = WINDOW_PRICE_ICON.bottomRight();
        for (int y = topLeft.getY(); y < bottomRight.getY(); y++) {
            for (int x = topLeft.getX(); x < bottomRight.getX(); x++) {
                meat += MEAT.test(image.getRGB(x, y)) ? 1 : 0;
            }
        }
        String price = text.read(frame, WINDOW_PRICE, ScoutReportReader.NUMBER).strip();
        return meat >= MIN_MEAT_PIXELS && PRICE.matcher(price).matches()
                ? Integer.parseInt(price.replace(",", "")) : -1;
    }

    Confirmed confirmed() {
        if (isMap()) {
            return Confirmed.MAP;
        }
        return text.read(frame, SLOTS_WINDOW_TITLE, ScoutReportReader.LINE).contains("March Queue")
                ? Confirmed.SLOTS_FULL : Confirmed.UNKNOWN;
    }

    private List<ScoutTarget> positions(List<AreaData> areas) {
        List<ScoutTarget> positions = new ArrayList<>();
        for (AreaData area : areas) {
            for (OcrSettingsData settings : List.of(POSITION_TEXT, ScoutReportReader.LINE)) {
                Matcher matcher = POSITION.matcher(text.read(frame, area, settings));
                if (matcher.find()) {
                    positions.add(new ScoutTarget(Integer.parseInt(matcher.group(1)),
                            Integer.parseInt(matcher.group(2)), ""));
                }
            }
        }
        return positions;
    }

    private static boolean shows(List<ScoutTarget> positions, ScoutTarget target) {
        return positions.stream().anyMatch(target::isSamePlace);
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

    private static AreaData area(int left, int top, int right, int bottom) {
        return new AreaData(new PointData(left, top), new PointData(right, bottom));
    }
}
