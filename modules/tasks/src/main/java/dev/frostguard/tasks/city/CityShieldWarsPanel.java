package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Frame evidence for City Bonus → Wars shield status and catalog Use rows.
 */
final class CityShieldWarsPanel {

    static final AreaData TIMER_AREA = CommonGameAreas.CITY_SHIELD_TIMER_OCR;
    static final AreaData SHIELD_ROW = CommonGameAreas.CITY_SHIELD_ROW;

    /** Green fill under an active Shield row on the Wars list. */
    static final int ACTIVE_GREEN_MIN_PIXELS = 800;

    private static final int USE_LEFT = 560;
    private static final int USE_RIGHT = 680;

    private CityShieldWarsPanel() {
    }

    enum Presence {
        ACTIVE,
        IDLE,
        UNKNOWN
    }

    record ActiveTimer(Presence presence, Duration remaining, int greenPixels) {
        boolean isActive() {
            return presence == Presence.ACTIVE && remaining != null && !remaining.isZero()
                    && !remaining.isNegative();
        }
    }

    record CatalogRow(AreaData useArea, AreaData titleArea, int midY) {
    }

    record UseTarget(CityShieldDurationEnum duration, AreaData tapArea, boolean enabled, boolean rechargeable) {
        static UseTarget paid(CityShieldDurationEnum duration, AreaData tapArea, boolean enabled) {
            return new UseTarget(duration, tapArea, enabled, false);
        }

        static UseTarget free(AreaData tapArea, boolean enabled) {
            return new UseTarget(null, tapArea, enabled, true);
        }
    }

    static ActiveTimer classifyActive(BufferedImage frame) {
        if (frame == null) {
            return new ActiveTimer(Presence.UNKNOWN, null, 0);
        }
        int green = countGreen(frame, TIMER_AREA);
        if (green < ACTIVE_GREEN_MIN_PIXELS) {
            // Widen to the full Shield row; idle list has no green bar.
            green = countGreen(frame, SHIELD_ROW);
            if (green < ACTIVE_GREEN_MIN_PIXELS) {
                return new ActiveTimer(Presence.IDLE, Duration.ZERO, green);
            }
        }
        return new ActiveTimer(Presence.ACTIVE, null, green);
    }

    static ActiveTimer withParsedTimer(ActiveTimer base, String ocrText) {
        if (base == null) {
            base = new ActiveTimer(Presence.UNKNOWN, null, 0);
        }
        Duration parsed = parseTimer(ocrText);
        if (parsed != null && !parsed.isZero() && !parsed.isNegative()) {
            return new ActiveTimer(Presence.ACTIVE, parsed, base.greenPixels());
        }
        if (base.presence() == Presence.ACTIVE) {
            return new ActiveTimer(Presence.ACTIVE, null, base.greenPixels());
        }
        return base;
    }

    static Duration parseTimer(String raw) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return GameTimeUtils.parseDuration(raw.trim());
        } catch (RuntimeException ignored) {
            return null;
        }
    }

    static Optional<UseTarget> useTarget(CityShieldDurationEnum duration, BufferedImage frame) {
        if (duration == null) {
            return Optional.empty();
        }
        AreaData tap = useArea(duration);
        boolean enabled = frame == null || isUseEnabled(frame, tap);
        return Optional.of(UseTarget.paid(duration, tap, enabled));
    }

    /** Minimum pale-cyan pixels for a usable rechargeable Left N/M charge pill. */
    static final int RECHARGEABLE_CHARGE_MIN_PIXELS = 400;
    static final double TITLE_MATCH_THRESHOLD = 82.0;
    static final double TITLE_MATCH_MARGIN = 4.0;
    /** Minimum gem-orange pixels for Buy & Use / Purchase confirm. */
    /** Dense enough for Buy &amp; Use / Purchase, above catalog chrome noise. */
    static final int GEM_ORANGE_MIN_PIXELS = 2_500;
    private static final int GEM_ORANGE_MIN_WIDTH = 120;
    private static final int GEM_ORANGE_MAX_HEIGHT = 280;

    /**
     * Top catalog row: rechargeable Protection Shield. Usable when the pale
     * cyan Left N/M charge pill is present; a red cooldown alone is not enough.
     */
    static Optional<UseTarget> rechargeableTarget(BufferedImage frame) {
        AreaData tap = rechargeableUseArea();
        boolean enabled = frame == null || isRechargeableChargeEnabled(frame, tap);
        return Optional.of(UseTarget.free(tap, enabled));
    }

    static AreaData rechargeableUseArea() {
        return AreaData.of(USE_LEFT, 220, USE_RIGHT, 300);
    }

    static boolean isRechargeableChargeEnabled(BufferedImage frame, AreaData area) {
        if (frame == null || area == null) {
            return false;
        }
        int charge = 0;
        int x0 = Math.max(0, area.origin().getX());
        int y0 = Math.max(0, area.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, area.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, area.extent().getY());
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (GameColors.isCityShieldChargeBlue(frame.getRGB(x, y))) {
                    charge++;
                }
            }
        }
        return charge >= RECHARGEABLE_CHARGE_MIN_PIXELS;
    }

    static AreaData useArea(CityShieldDurationEnum duration) {
        int midY = switch (duration) {
            case HOURS_2 -> 415;
            case HOURS_8 -> 549;
            case HOURS_12 -> 697;
            case HOURS_24 -> 846;
            case HOURS_72 -> 994;
        };
        return AreaData.of(USE_LEFT, midY - 24, USE_RIGHT, midY + 24);
    }

    /**
     * Visible paid Use pills on the Wars catalog. The rechargeable Left N/M
     * control sits near y=415 and matches the same blue test, so paid-row
     * scanning starts below it. The old fixed Y table treated that control as
     * the 2h Use row, so a configured 24h tap landed on 12h.
     */
    static List<CatalogRow> catalogRows(BufferedImage frame) {
        List<CatalogRow> rows = new ArrayList<>();
        if (frame == null) {
            return rows;
        }
        int height = frame.getHeight();
        int width = frame.getWidth();
        int scanTop = 470;
        int scanBottom = Math.min(height, 1200);
        boolean[] inBand = new boolean[height];
        for (int y = scanTop; y < scanBottom; y++) {
            int blue = 0;
            for (int x = USE_LEFT; x < Math.min(width, USE_RIGHT); x++) {
                if (isUseBlue(frame.getRGB(x, y))) {
                    blue++;
                }
            }
            inBand[y] = blue >= 40;
        }
        int y = scanTop;
        while (y < scanBottom) {
            if (!inBand[y]) {
                y++;
                continue;
            }
            int top = y;
            while (y < scanBottom && inBand[y]) {
                y++;
            }
            int bottom = y - 1;
            int band = bottom - top + 1;
            if (band < 48 || band > 80) {
                continue;
            }
            int midY = (top + bottom) / 2;
            AreaData use = AreaData.of(USE_LEFT, top, USE_RIGHT, bottom);
            // Duration title sits in the upper half of the card, left of Use.
            AreaData title = AreaData.of(170, Math.max(0, midY - 55), 310, Math.max(1, midY - 10));
            rows.add(new CatalogRow(use, title, midY));
        }
        return rows;
    }

    static Optional<UseTarget> chooseUse(boolean preferFree, CityShieldDurationEnum duration, BufferedImage frame) {
        if (preferFree) {
            Optional<UseTarget> free = rechargeableTarget(frame);
            if (free.isPresent() && free.get().enabled()) {
                return free;
            }
        }
        // Paid rows are selected from OCR titles. The old fixed Y table was one
        // row high: configured 24h tapped the 12h Use pill on 2027-01-01.
        return Optional.empty();
    }

    static Optional<UseTarget> paidTarget(CityShieldDurationEnum duration, CatalogRow row, BufferedImage frame) {
        if (duration == null || row == null) {
            return Optional.empty();
        }
        boolean enabled = frame == null || isUseEnabled(frame, row.useArea());
        return Optional.of(UseTarget.paid(duration, row.useArea(), enabled));
    }

    static Optional<CatalogRow> rowForDuration(BufferedImage frame, List<CatalogRow> rows,
            CityShieldDurationEnum duration) {
        if (frame == null || rows == null || duration == null) {
            return Optional.empty();
        }
        RawImageData raw = ImageConverter.enlarge(frame, AreaData.fullScreen(), 1);
        for (CatalogRow row : rows) {
            if (duration == matchCatalogDuration(raw, row.titleArea()).orElse(null)) {
                return Optional.of(row);
            }
        }
        return Optional.empty();
    }

    static Optional<CityShieldDurationEnum> matchCatalogDuration(RawImageData frame, AreaData titleArea) {
        return bestDurationMatch(frame, titleArea, false);
    }

    static Optional<CityShieldDurationEnum> matchObtainDuration(BufferedImage frame) {
        if (frame == null) {
            return Optional.empty();
        }
        RawImageData raw = ImageConverter.enlarge(frame, AreaData.fullScreen(), 1);
        AreaData item = CommonGameAreas.CITY_SHIELD_OBTAIN_ITEM_OCR;
        Optional<CityShieldDurationEnum> obtainStyle = bestObtainDurationMatch(raw, item);
        if (obtainStyle.isPresent()) {
            return obtainStyle;
        }
        return bestDurationMatch(invertRegion(raw, item), item, true);
    }

    /**
     * Obtain more titles are larger dark-on-light glyphs. Catalog templates
     * miss them, and OCR of this dialog keeps the leading duration digit.
     */
    static Optional<CityShieldDurationEnum> durationFromObtainTitle(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return Optional.empty();
        }
        CityShieldDurationEnum found = null;
        for (CityShieldDurationEnum duration : CityShieldDurationEnum.values()) {
            if (!catalogTitleMentions(ocrText, duration)) {
                continue;
            }
            if (found != null) {
                return Optional.empty();
            }
            found = duration;
        }
        return Optional.ofNullable(found);
    }

    private static Optional<CityShieldDurationEnum> bestObtainDurationMatch(
            RawImageData frame, AreaData item) {
        CityShieldDurationEnum best = null;
        double bestScore = 0;
        double second = 0;
        for (CityShieldDurationEnum duration : new CityShieldDurationEnum[] {
                CityShieldDurationEnum.HOURS_12, CityShieldDurationEnum.HOURS_24}) {
            String template = duration == CityShieldDurationEnum.HOURS_12
                    ? TemplatesEnum.CITY_SHIELD_OBTAIN_TITLE_12H.getTemplate()
                    : TemplatesEnum.CITY_SHIELD_OBTAIN_TITLE_24H.getTemplate();
            ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                    frame, template, item.topLeft(), item.bottomRight(), TITLE_MATCH_THRESHOLD);
            if (hit == null || !hit.isFound() || hit.getMatchScore() < TITLE_MATCH_THRESHOLD) {
                continue;
            }
            if (hit.getMatchScore() > bestScore) {
                second = bestScore;
                bestScore = hit.getMatchScore();
                best = duration;
            } else if (hit.getMatchScore() > second) {
                second = hit.getMatchScore();
            }
        }
        if (best == null || bestScore - second < TITLE_MATCH_MARGIN) {
            return Optional.empty();
        }
        return Optional.of(best);
    }

    private static Optional<CityShieldDurationEnum> bestDurationMatch(
            RawImageData frame, AreaData area, boolean alreadyLocal) {
        if (frame == null || area == null) {
            return Optional.empty();
        }
        CityShieldDurationEnum best = null;
        double bestScore = 0;
        double second = 0;
        PointData tl = alreadyLocal ? new PointData(0, 0) : area.topLeft();
        PointData br = alreadyLocal
                ? new PointData(frame.getWidth(), frame.getHeight())
                : area.bottomRight();
        for (CityShieldDurationEnum duration : CityShieldDurationEnum.values()) {
            ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                    frame, catalogTitleTemplate(duration), tl, br, TITLE_MATCH_THRESHOLD);
            if (hit == null || !hit.isFound()) {
                continue;
            }
            // "2h" is a suffix of "12h" and "72h". Keep only a match that starts
            // at the left edge of the duration title.
            int leftLimit = alreadyLocal ? 24 : area.origin().getX() + 24;
            int hitX = hit.getHitX();
            if (hitX > leftLimit) {
                continue;
            }
            if (hit.getMatchScore() > bestScore) {
                second = bestScore;
                bestScore = hit.getMatchScore();
                best = duration;
            } else if (hit.getMatchScore() > second) {
                second = hit.getMatchScore();
            }
        }
        if (best == null || bestScore < TITLE_MATCH_THRESHOLD
                || bestScore - second < TITLE_MATCH_MARGIN) {
            return Optional.empty();
        }
        return Optional.of(best);
    }

    private static String catalogTitleTemplate(CityShieldDurationEnum duration) {
        return switch (duration) {
            case HOURS_2 -> TemplatesEnum.CITY_SHIELD_TITLE_2H.getTemplate();
            case HOURS_8 -> TemplatesEnum.CITY_SHIELD_TITLE_8H.getTemplate();
            case HOURS_12 -> TemplatesEnum.CITY_SHIELD_TITLE_12H.getTemplate();
            case HOURS_24 -> TemplatesEnum.CITY_SHIELD_TITLE_24H.getTemplate();
            case HOURS_72 -> TemplatesEnum.CITY_SHIELD_TITLE_72H.getTemplate();
        };
    }

    private static RawImageData invertRegion(RawImageData frame, AreaData area) {
        int x0 = Math.max(0, area.origin().getX());
        int y0 = Math.max(0, area.origin().getY());
        int x1 = Math.min(frame.getWidth(), area.extent().getX());
        int y1 = Math.min(frame.getHeight(), area.extent().getY());
        int w = Math.max(1, x1 - x0);
        int h = Math.max(1, y1 - y0);
        BufferedImage inverted = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        BufferedImage source = ImageConverter.toBufferedImage(frame);
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int rgb = source.getRGB(x0 + x, y0 + y);
                int r = 255 - ((rgb >> 16) & 0xFF);
                int g = 255 - ((rgb >> 8) & 0xFF);
                int b = 255 - (rgb & 0xFF);
                inverted.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
        }
        return ImageConverter.enlarge(inverted, AreaData.of(0, 0, w, h), 1);
    }

    static boolean remainingMatchesDuration(Duration remaining, CityShieldDurationEnum duration) {
        if (remaining == null || duration == null) {
            return false;
        }
        Duration floor = duration.duration().multipliedBy(8).dividedBy(10);
        return remaining.compareTo(floor) >= 0;
    }

    private static boolean isUseBlue(int rgb) {
        int r = (rgb >> 16) & 0xFF;
        int g = (rgb >> 8) & 0xFF;
        int b = rgb & 0xFF;
        return b > 170 && g > 130 && r < 140 && b > r + 50;
    }

    static boolean catalogTitleMentions(String ocrText, CityShieldDurationEnum duration) {
        if (ocrText == null || duration == null) {
            return false;
        }
        String normalized = ocrText.toLowerCase(Locale.ROOT).replace(" ", "");
        String needle = duration.label().toLowerCase(Locale.ROOT) + "shield";
        int idx = normalized.indexOf(needle);
        if (idx < 0) {
            return false;
        }
        // Reject "12h Shield" matching the "2h" needle.
        return idx == 0 || !Character.isDigit(normalized.charAt(idx - 1));
    }

    static boolean isUseEnabled(BufferedImage frame, AreaData area) {
        if (frame == null || area == null) {
            return false;
        }
        int blue = 0;
        int grey = 0;
        int x0 = Math.max(0, area.origin().getX());
        int y0 = Math.max(0, area.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, area.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, area.extent().getY());
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int rgb = frame.getRGB(x, y);
                if (GameColors.isIntelExecuteBlue(rgb) || GameColors.isArenaChallengeBlue(rgb)) {
                    blue++;
                } else if (GameColors.isArenaChallengeGrey(rgb)) {
                    grey++;
                }
            }
        }
        return blue >= 400 && blue > grey;
    }

    static int countGreen(BufferedImage frame, AreaData area) {
        int count = 0;
        int x0 = Math.max(0, area.origin().getX());
        int y0 = Math.max(0, area.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, area.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, area.extent().getY());
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (GameColors.isVividGreen(frame.getRGB(x, y))) {
                    count++;
                }
            }
        }
        return count;
    }

    static PointData shieldRowTap() {
        return new PointData(360, 240);
    }

    enum BuyDialog {
        NONE,
        OBTAIN_MORE,
        PURCHASE_CONFIRM,
        REPLACE_CONFIRM
    }

    /**
     * After tapping Use with Owned: 0 the game shows Obtain more (Buy &amp; Use)
     * then often a Purchase gem confirm. Inventory Use skips both. Replacing an
     * active shield raises Confirmation, which is not a gem spend.
     */
    static BuyDialog classifyBuyDialog(BufferedImage frame, String titleOcr) {
        if (frame == null) {
            return BuyDialog.NONE;
        }
        String normalized = titleOcr == null ? "" : titleOcr.toLowerCase(Locale.ROOT);
        boolean obtainText = normalized.contains("obtain") || normalized.contains("owned");
        boolean purchaseText = normalized.contains("purchase")
                || normalized.contains("confirm to spend")
                || normalized.contains("spend");
        boolean replaceText = (normalized.contains("confirmation")
                || normalized.contains("replace your existing")
                || normalized.contains("activate anyway"))
                && !purchaseText && !obtainText;
        Optional<AreaData> orange = findGemSpendButton(frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH);
        Optional<AreaData> replaceConfirm = findReplaceConfirmButton(frame);
        // Obtain more is the first gem dialog. A noisy Purchase-region OCR must
        // not skip Buy & Use and treat that orange button as the later confirm.
        if (obtainText && orange.isPresent()) {
            return BuyDialog.OBTAIN_MORE;
        }
        if (purchaseText && orange.isPresent()) {
            return BuyDialog.PURCHASE_CONFIRM;
        }
        // Catalog Use pills are also blue on the right. Replace Confirmation is
        // the pair of left Cancel orange and right Confirm blue.
        if (replaceText || (replaceConfirm.isPresent() && orange.isPresent()
                && ((orange.get().origin().getX() + orange.get().extent().getX()) / 2) < 300)) {
            return BuyDialog.REPLACE_CONFIRM;
        }
        // Color-only fallback when OCR misses the title but the orange CTA is present.
        if (orange.isPresent()) {
            AreaData tap = orange.get();
            int midX = (tap.origin().getX() + tap.extent().getX()) / 2;
            int midY = (tap.origin().getY() + tap.extent().getY()) / 2;
            // Replace Confirmation paints Cancel orange on the left. A 2027-01-01
            // miss treated that left control as a gem Purchase and cancelled.
            if (midX < 300 && midY >= 750) {
                return BuyDialog.REPLACE_CONFIRM;
            }
            // Purchase confirm sits lower on 720x1280 than Obtain more Buy & Use.
            return midY >= 650 ? BuyDialog.PURCHASE_CONFIRM : BuyDialog.OBTAIN_MORE;
        }
        return BuyDialog.NONE;
    }

    static Optional<AreaData> findGemSpendButton(BufferedImage frame, AreaData search) {
        if (frame == null || search == null) {
            return Optional.empty();
        }
        int x0 = Math.max(0, search.origin().getX());
        int y0 = Math.max(0, search.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, search.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, search.extent().getY());
        boolean[][] orange = new boolean[y1 - y0 + 1][x1 - x0 + 1];
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                orange[y - y0][x - x0] = GameColors.isGemSpendOrange(frame.getRGB(x, y))
                        || GameColors.isActionOrange(frame.getRGB(x, y));
            }
        }
        AreaData best = null;
        int bestPixels = 0;
        boolean[][] seen = new boolean[orange.length][orange[0].length];
        for (int y = 0; y < orange.length; y++) {
            for (int x = 0; x < orange[0].length; x++) {
                if (!orange[y][x] || seen[y][x]) {
                    continue;
                }
                int[] box = floodOrange(orange, seen, x, y);
                int pixels = box[4];
                int width = box[2] - box[0];
                int height = box[3] - box[1];
                // The 12h shield icon has an orange frame. Unioning it with Buy & Use
                // made the tap miss the button on 2027-01-01.
                if (pixels < GEM_ORANGE_MIN_PIXELS
                        || width < GEM_ORANGE_MIN_WIDTH
                        || height < 40
                        || height > GEM_ORANGE_MAX_HEIGHT) {
                    continue;
                }
                if (pixels > bestPixels) {
                    bestPixels = pixels;
                    best = AreaData.of(box[0] + x0, box[1] + y0, box[2] + x0, box[3] + y0);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    static Optional<AreaData> findReplaceConfirmButton(BufferedImage frame) {
        if (frame == null) {
            return Optional.empty();
        }
        AreaData search = CommonGameAreas.CITY_SHIELD_REPLACE_CONFIRM_SEARCH;
        int x0 = Math.max(0, search.origin().getX());
        int y0 = Math.max(0, search.origin().getY());
        int x1 = Math.min(frame.getWidth() - 1, search.extent().getX());
        int y1 = Math.min(frame.getHeight() - 1, search.extent().getY());
        boolean[][] blue = new boolean[y1 - y0 + 1][x1 - x0 + 1];
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                int rgb = frame.getRGB(x, y);
                blue[y - y0][x - x0] = GameColors.isReplenishAllBlue(rgb)
                        || GameColors.isIntelExecuteBlue(rgb);
            }
        }
        AreaData best = null;
        int bestPixels = 0;
        boolean[][] seen = new boolean[blue.length][blue[0].length];
        for (int y = 0; y < blue.length; y++) {
            for (int x = 0; x < blue[0].length; x++) {
                if (!blue[y][x] || seen[y][x]) {
                    continue;
                }
                int[] box = floodOrange(blue, seen, x, y);
                int width = box[2] - box[0];
                int height = box[3] - box[1];
                if (box[4] < 2_000 || width < 140 || height < 40 || height > 100) {
                    continue;
                }
                int midX = (box[0] + box[2]) / 2 + x0;
                if (midX < 400) {
                    continue;
                }
                if (box[4] > bestPixels) {
                    bestPixels = box[4];
                    best = AreaData.of(box[0] + x0, box[1] + y0, box[2] + x0, box[3] + y0);
                }
            }
        }
        return Optional.ofNullable(best);
    }

    private static int[] floodOrange(boolean[][] orange, boolean[][] seen, int startX, int startY) {
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        queue.add(new int[] {startX, startY});
        seen[startY][startX] = true;
        int minX = startX;
        int minY = startY;
        int maxX = startX;
        int maxY = startY;
        int pixels = 0;
        while (!queue.isEmpty()) {
            int[] point = queue.removeFirst();
            pixels++;
            minX = Math.min(minX, point[0]);
            minY = Math.min(minY, point[1]);
            maxX = Math.max(maxX, point[0]);
            maxY = Math.max(maxY, point[1]);
            for (int[] step : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
                int nx = point[0] + step[0];
                int ny = point[1] + step[1];
                if (nx < 0 || ny < 0 || ny >= orange.length || nx >= orange[0].length
                        || seen[ny][nx] || !orange[ny][nx]) {
                    continue;
                }
                seen[ny][nx] = true;
                queue.add(new int[] {nx, ny});
            }
        }
        return new int[] {minX, minY, maxX, maxY, pixels};
    }

    static boolean mentionsObtainMore(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        return ocrText.toLowerCase(Locale.ROOT).contains("obtain");
    }

    static boolean mentionsOwnedZero(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String normalized = ocrText.toLowerCase(Locale.ROOT).replace(" ", "");
        return normalized.contains("owned:0") || normalized.contains("owned0");
    }
}
