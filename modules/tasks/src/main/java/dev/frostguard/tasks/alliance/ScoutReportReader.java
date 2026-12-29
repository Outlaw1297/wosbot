package dev.frostguard.tasks.alliance;

import java.awt.Color;
import java.awt.image.BufferedImage;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.alliance.ScoutReport.Count;
import dev.frostguard.tasks.alliance.ScoutReport.Tier;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutReport.Troops;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * Reads the pages of one scout report in Mail. The expanded troop list is longer than the screen, so it is
 * collected from several overlapping frames. {@link ScoutReport#reconciled()} decides whether the result holds.
 */
final class ScoutReportReader {

    static final AreaData POSITION = area(150, 322, 440, 354);
    static final AreaData POWER = area(490, 283, 700, 316);
    static final AreaData TOTAL = area(478, 645, 610, 680);
    static final AreaData TIME = area(568, 120, 702, 156);
    static final AreaData BATTLE = area(180, 275, 540, 315);
    /** The Troop Type Ratio button moves with the width of the total next to it. */
    private static final AreaData INFO_BUTTON_ROW = area(420, 560, 660, 591);
    private static final int INFO_BUTTON_SIZE = 30;
    /** Scout reports have 569 to 587 pixels of this colour in the button, battle reports at most 13. */
    private static final int MIN_INFO_BUTTON_PIXELS = 400;
    private static final int[] INFO_BUTTON_COLOR = {159, 141, 127};
    private static final int COLOR_TOLERANCE = 12;
    static final AreaData FAILURE = area(30, 280, 690, 360);
    /** Infantry, lancer and marksman share in the Troop Type Ratio popup. */
    static final List<AreaData> SHARES = List.of(area(300, 725, 410, 756), area(430, 725, 540, 756),
            area(560, 725, 670, 756));
    static final List<AreaData> TROOP_COLUMNS = List.of(area(128, 135, 350, 1185), area(459, 135, 670, 1185));
    static final AreaData STATS = area(28, 135, 690, 1185);

    static final OcrSettingsData LINE = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE).build();
    static final OcrSettingsData NUMBER = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .allowedGlyphs("0123456789,.%MKB").build();
    static final OcrSettingsData BLOCK = OcrSettingsData.builder().textLayout(TextLayout.TEXT_BLOCK).build();
    /** Finds single lines that the block layout drops next to the troop icons. */
    static final OcrSettingsData SPARSE = OcrSettingsData.builder().textLayout(TextLayout.SPARSE).build();

    /** The time is written in white on a picture. */
    static final OcrSettingsData WHITE_TIME = OcrSettingsData.builder().textLayout(TextLayout.SINGLE_LINE)
            .isolateForeground(true).targetColor(Color.WHITE).allowedGlyphs("0123456789:").build();

    /** The end of the date can come along in front. */
    private static final Pattern TIME_TEXT = Pattern.compile("([01]\\d|2[0-3]):([0-5]\\d):([0-5]\\d)$");
    private static final Pattern POSITION_TEXT = Pattern.compile("X\\s*:?\\s*(\\d{1,4})\\D+?(\\d{1,4})\\D*$");
    private static final Pattern SHARE_TEXT = Pattern.compile("(\\d{1,3})(?:\\.(\\d{1,2}))?%");
    private static final Pattern POWER_TEXT = Pattern.compile("\\d+(?:\\.\\d)?[KMB]?");
    // Counts from 1,000 up carry a comma, so three digits after it end the count even when the person icon of a
    // following reinforcement row is read as another digit. Without a comma, a fourth digit means a lost comma.
    private static final Pattern TROOP_LINE = Pattern.compile("([A-Z][a-z]{3,7})\\s*([A-Za-z]{6,8})\\s*"
            + "(\\d{1,3}\\.?\\d[KM](?![a-z])|\\d{1,3}(?:[,.]\\d{3})+|\\d{1,3}(?!\\d|[A-Z]?\\s\\d)|\\d{3}(?=\\d\\s\\d))");
    /** Reinforcing players follow the owner's troops with their alliance tag and name. */
    private static final Pattern REINFORCEMENT = Pattern.compile(
            "(?:nfantry|ancer|arksman)\\s*\\d[\\d.,]*[KM]?\\W{0,3}\\[\\w{3}[\\])|]");
    private static final int MISREAD_LETTERS = 2;
    private static final Pattern STAT = Pattern.compile(
            "([Il]?nfantry|Lancer|Marksman)\\s+(Attack|Defense|Lethality|Health)\\W+?(\\d+\\.\\d)\\s*%?");

    private static final Pattern END_OF_TROOPS = Pattern.compile("Marksman\\s+Health");

    @FunctionalInterface
    interface TextSource {
        /** Returns an empty text when nothing could be read. */
        String read(RawImageData frame, AreaData area, OcrSettingsData settings);
    }

    private final TextSource text;

    ScoutReportReader(TextSource text) {
        this.text = text;
    }

    Optional<ScoutTarget> position(RawImageData page) {
        Matcher matcher = POSITION_TEXT.matcher(text.read(page, POSITION, LINE).strip());
        return matcher.find()
                ? Optional.of(new ScoutTarget(Integer.parseInt(matcher.group(1)), Integer.parseInt(matcher.group(2)), ""))
                : Optional.empty();
    }

    /** Every mail page shows when it arrived. The date does not read reliably, so only the time of day is used. */
    Optional<LocalTime> time(RawImageData page) {
        Matcher matcher = TIME_TEXT.matcher(text.read(page, TIME, WHITE_TIME).strip());
        return matcher.find() ? Optional.of(LocalTime.parse(matcher.group())) : Optional.empty();
    }

    /** Only scout reports have the button that opens the Troop Type Ratio popup. */
    Optional<AreaData> infoButton(RawImageData page) {
        BufferedImage image = ImageConverter.toBufferedImage(page);
        int left = INFO_BUTTON_ROW.topLeft().getX();
        int[] columns = new int[INFO_BUTTON_ROW.bottomRight().getX() - left];
        for (int y = INFO_BUTTON_ROW.topLeft().getY(); y < INFO_BUTTON_ROW.bottomRight().getY(); y++) {
            for (int x = 0; x < columns.length; x++) {
                columns[x] += isInfoButtonColor(image.getRGB(left + x, y)) ? 1 : 0;
            }
        }
        int most = 0;
        int start = 0;
        for (int x = 0; x + INFO_BUTTON_SIZE <= columns.length; x++) {
            int pixels = Arrays.stream(columns, x, x + INFO_BUTTON_SIZE).sum();
            if (pixels > most) {
                most = pixels;
                start = x;
            }
        }
        return most < MIN_INFO_BUTTON_PIXELS ? Optional.empty()
                : Optional.of(area(left + start + 5, 565, left + start + INFO_BUTTON_SIZE - 5, 586));
    }

    private static boolean isInfoButtonColor(int rgb) {
        return Math.abs((rgb >> 16 & 0xFF) - INFO_BUTTON_COLOR[0]) <= COLOR_TOLERANCE
                && Math.abs((rgb >> 8 & 0xFF) - INFO_BUTTON_COLOR[1]) <= COLOR_TOLERANCE
                && Math.abs((rgb & 0xFF) - INFO_BUTTON_COLOR[2]) <= COLOR_TOLERANCE;
    }

    boolean isBattle(RawImageData page) {
        return text.read(page, BATTLE, LINE).contains("Battle Overview");
    }

    /** The troop list ends with the stat bonuses. */
    boolean isEndOfTroops(RawImageData frame) {
        return END_OF_TROOPS.matcher(text.read(frame, STATS, BLOCK)).find();
    }

    /** A city can raise its shield while the scout is on its way. The page then names no city. */
    boolean isFailure(RawImageData page) {
        return text.read(page, FAILURE, LINE).toLowerCase(Locale.ROOT).contains("scouting failed");
    }

    /**
     * @param page the top of the report
     * @param ratioPopup the same page with the Troop Type Ratio popup open
     * @param troopFrames the expanded troop list from top to bottom
     */
    Optional<ScoutReport> read(ScoutTarget target, RawImageData page, RawImageData ratioPopup,
                               List<RawImageData> troopFrames) {
        Optional<Count> total = count(text.read(page, TOTAL, NUMBER));
        Map<TroopType, Integer> shares = new EnumMap<>(TroopType.class);
        for (TroopType type : TroopType.values()) {
            share(text.read(ratioPopup, SHARES.get(type.ordinal()), NUMBER)).ifPresent(share -> shares.put(type, share));
        }
        List<String> columns = texts(troopFrames, TROOP_COLUMNS);
        List<Troops> troops = troops(columns);
        // The owner's row can scroll into the first frame, so only a tag right after a troop count is a guest.
        boolean reinforced = columns.stream().anyMatch(column -> REINFORCEMENT.matcher(column).find());
        boolean empty = total.isPresent() && total.get().highest() == 0;
        if (total.isEmpty() || shares.size() < TroopType.values().length || troops.isEmpty() != empty) {
            return Optional.empty();
        }
        String power = text.read(page, POWER, NUMBER).strip();
        return new ScoutReport(target, POWER_TEXT.matcher(power).matches() ? power : "", total.get(),
                reinforced, reinforced || empty ? Map.of() : shares, troops, stats(statFrames(page, troopFrames)))
                .reconciled();
    }

    /** Large areas take seconds each and dozens are needed per report, so they are read at the same time. */
    private List<String> texts(List<RawImageData> frames, List<AreaData> areas) {
        List<Supplier<String>> readings = new ArrayList<>();
        for (RawImageData frame : frames) {
            for (AreaData area : areas) {
                for (OcrSettingsData layout : List.of(BLOCK, SPARSE)) {
                    readings.add(() -> text.read(frame, area, layout));
                }
            }
        }
        return readings.parallelStream().map(Supplier::get).toList();
    }

    private static List<RawImageData> statFrames(RawImageData page, List<RawImageData> troopFrames) {
        List<RawImageData> frames = new ArrayList<>(troopFrames);
        frames.add(page);
        return frames;
    }

    private static List<Troops> troops(List<String> columns) {
        Map<List<Object>, Map<Count, Integer>> readings = new HashMap<>();
        for (String column : columns) {
            for (Troops line : parseColumn(column)) {
                readings.computeIfAbsent(List.of(line.tier(), line.type()), key -> new LinkedHashMap<>())
                        .merge(line.count(), 1, Integer::sum);
            }
        }
        return readings.entrySet().stream()
                .map(entry -> new Troops((Tier) entry.getKey().get(0), (TroopType) entry.getKey().get(1),
                        entry.getValue().entrySet().stream().max(Map.Entry.comparingByValue()).orElseThrow().getKey()))
                .sorted(Comparator.comparing(Troops::tier).reversed().thenComparing(Troops::type))
                .toList();
    }

    /** Every troop shows its name above its count. The text arrives without line breaks. */
    static List<Troops> parseColumn(String column) {
        List<Troops> troops = new ArrayList<>();
        Matcher matcher = TROOP_LINE.matcher(column);
        while (matcher.find()) {
            Tier tier = closest(Tier.values(), matcher.group(1));
            TroopType type = closest(TroopType.values(), matcher.group(2));
            Optional<Count> count = count(matcher.group(3));
            if (tier != null && type != null && count.isPresent()) {
                troops.add(new Troops(tier, type, count.get()));
            }
        }
        return troops;
    }

    /** The game always shows one decimal before the unit, so "12M" is a "1.2M" that lost its point. */
    static Optional<Count> count(String shown) {
        String text = shown.replaceAll("^[^0-9]+|[^0-9KM]+$", "");
        return Count.parse(text.replaceFirst("^(\\d{1,3})(\\d)([KM])$", "$1.$2$3").replaceAll("\\.(?=\\d{3})", ","));
    }

    static Optional<Integer> share(String shown) {
        Matcher matcher = SHARE_TEXT.matcher(shown.strip());
        if (!matcher.matches()) {
            return Optional.empty();
        }
        String decimals = matcher.group(2) == null ? "" : matcher.group(2);
        return Optional.of(Integer.parseInt(matcher.group(1)) * 100 + Integer.parseInt((decimals + "00").substring(0, 2)));
    }

    /** No total backs these numbers up, so a bonus whose readings disagree without a majority is left out. */
    private Map<String, Double> stats(List<RawImageData> frames) {
        Map<String, Map<Double, Integer>> readings = new LinkedHashMap<>();
        for (String shown : texts(frames, List.of(STATS))) {
            Matcher matcher = STAT.matcher(shown);
            while (matcher.find()) {
                String type = matcher.group(1).endsWith("nfantry") ? "Infantry" : matcher.group(1);
                readings.computeIfAbsent(type + " " + matcher.group(2), key -> new HashMap<>())
                        .merge(Double.parseDouble(matcher.group(3)), 1, Integer::sum);
            }
        }
        Map<String, Double> stats = new LinkedHashMap<>();
        readings.forEach((name, values) -> {
            int most = Collections.max(values.values());
            List<Double> favourites = values.keySet().stream().filter(value -> values.get(value) == most).toList();
            if (favourites.size() == 1) {
                stats.put(name, favourites.get(0));
            }
        });
        return stats;
    }

    /** The only name within a few misread letters, or {@code null}. */
    private static <E extends Enum<E>> E closest(E[] values, String word) {
        E closest = null;
        int fewest = MISREAD_LETTERS + 1;
        for (E value : values) {
            int misread = distance(value.name(), word.toUpperCase(Locale.ROOT));
            if (misread < fewest) {
                closest = value;
                fewest = misread;
            } else if (misread == fewest) {
                closest = null;
            }
        }
        return closest;
    }

    private static int distance(String expected, String read) {
        int[] previous = new int[read.length() + 1];
        for (int j = 0; j <= read.length(); j++) {
            previous[j] = j;
        }
        for (int i = 1; i <= expected.length(); i++) {
            int[] current = new int[read.length() + 1];
            current[0] = i;
            for (int j = 1; j <= read.length(); j++) {
                int replaced = previous[j - 1] + (expected.charAt(i - 1) == read.charAt(j - 1) ? 0 : 1);
                current[j] = Math.min(replaced, Math.min(previous[j], current[j - 1]) + 1);
            }
            previous = current;
        }
        return previous[read.length()];
    }

    private static AreaData area(int left, int top, int right, int bottom) {
        return new AreaData(new PointData(left, top), new PointData(right, bottom));
    }
}
