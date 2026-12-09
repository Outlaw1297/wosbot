package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.convert.GameTimeUtils;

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

    static Optional<UseTarget> chooseUse(boolean preferFree, CityShieldDurationEnum duration, BufferedImage frame) {
        if (preferFree) {
            Optional<UseTarget> free = rechargeableTarget(frame);
            if (free.isPresent() && free.get().enabled()) {
                return free;
            }
        }
        return useTarget(duration, frame);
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
        PURCHASE_CONFIRM
    }

    /**
     * After tapping Use with Owned: 0 the game shows Obtain more (Buy &amp; Use)
     * then often a Purchase gem confirm. Inventory Use skips both.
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
        Optional<AreaData> orange = findGemSpendButton(frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH);
        if (purchaseText && orange.isPresent()) {
            return BuyDialog.PURCHASE_CONFIRM;
        }
        if (obtainText && orange.isPresent()) {
            return BuyDialog.OBTAIN_MORE;
        }
        // Color-only fallback when OCR misses the title but the orange CTA is present.
        if (orange.isPresent()) {
            AreaData tap = orange.get();
            int midY = (tap.origin().getY() + tap.extent().getY()) / 2;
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
        int count = 0;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int maxX = 0;
        int maxY = 0;
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                if (GameColors.isGemSpendOrange(frame.getRGB(x, y))
                        || GameColors.isActionOrange(frame.getRGB(x, y))) {
                    count++;
                    minX = Math.min(minX, x);
                    minY = Math.min(minY, y);
                    maxX = Math.max(maxX, x);
                    maxY = Math.max(maxY, y);
                }
            }
        }
        if (count < GEM_ORANGE_MIN_PIXELS) {
            return Optional.empty();
        }
        int width = maxX - minX;
        int height = maxY - minY;
        // Reject scattered chrome that spans the whole dialog search (catalog noise).
        if (width < GEM_ORANGE_MIN_WIDTH || height < 40 || height > GEM_ORANGE_MAX_HEIGHT) {
            return Optional.empty();
        }
        return Optional.of(AreaData.of(minX, minY, maxX, maxY));
    }

    static boolean mentionsOwnedZero(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return false;
        }
        String normalized = ocrText.toLowerCase(Locale.ROOT).replace(" ", "");
        return normalized.contains("owned:0") || normalized.contains("owned0");
    }
}
