package dev.frostguard.tasks.events;

import java.awt.image.BufferedImage;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.color.GameColors;

/**
 * Measured Journey of Light regions from 720x1280 event frames (Dia 2026-12-13
 * and operator captures the same evening).
 */
final class JourneyOfLightLayout {

    private static final Pattern GEM_COST = Pattern.compile("(\\d{1,2}[,.]?\\d{3})");

    /** Second queue (index 1) costs 2000 gems; third (index 2) costs 10000. */
    static final int SECOND_QUEUE_GEM_COST = 2000;
    static final int THIRD_QUEUE_GEM_COST = 10000;

    static final PointData MY_TREASURES_TAB = new PointData(480, 310);
    static final PointData JOURNEY_TAB = new PointData(200, 310);

    /**
     * Left primary action swaps labels by queue state on the same fill:
     * green Claim All, blue Dispatch All, grey while waiting.
     */
    static final PointData DISPATCH_ALL_TOP_LEFT = new PointData(50, 1145);
    static final PointData DISPATCH_ALL_BOTTOM_RIGHT = new PointData(290, 1230);
    static final AreaData PRIMARY_ACTION_BUTTON = AreaData.of(
            DISPATCH_ALL_TOP_LEFT.getX(), DISPATCH_ALL_TOP_LEFT.getY(),
            DISPATCH_ALL_BOTTOM_RIGHT.getX(), DISPATCH_ALL_BOTTOM_RIGHT.getY());

    static final AreaData EMPLOY_CONFIRM_BODY = AreaData.of(80, 520, 640, 760);
    static final AreaData EMPLOY_CONFIRM_BUTTON = AreaData.of(400, 780, 640, 860);
    static final AreaData EMPLOY_CANCEL_BUTTON = AreaData.of(80, 780, 340, 860);

    static final AreaData ASSEMBLE_CONFIRM_MAX = AreaData.of(560, 930, 680, 1010);
    static final AreaData ASSEMBLE_CONFIRM_BUTTON = AreaData.of(380, 1035, 640, 1110);
    static final AreaData ASSEMBLE_CANCEL_BUTTON = AreaData.of(80, 1035, 340, 1110);

    /**
     * Common / Premium Assemble fills on My Treasures (Enable sits to the left).
     * Measured on 2026-12-13 fixtures: button row sits near y=730-770.
     */
    static final AreaData[] TREASURE_ASSEMBLE_BUTTONS = {
            AreaData.of(250, 730, 350, 770),
            AreaData.of(540, 730, 640, 770),
    };

    private static final int BLUE_ENABLED_MIN = 400;
    private static final int GREEN_ENABLED_MIN = 400;

    private JourneyOfLightLayout() {
    }

    /**
     * Queue slot tap targets and timer OCR bands, left to right.
     * Running expeditions show anti-aliased white {@code HH:MM:SS} above the
     * Finish control. Employ tiles do not. The digits sat at y=1044-1058 on the
     * 13 Dec 2026 frame and at y=1040-1054 on 17 Dec, when the old band from
     * y=1042 clipped their tops and every read came back garbled. The band
     * spans both, between "Duration" (ends by y=1030) and "Finish" (from y=1086).
     */
    static QueueSlot[] queueSlots() {
        return new QueueSlot[] {
                new QueueSlot(1, new PointData(115, 1040), AreaData.of(50, 1034, 180, 1064), AreaData.of(55, 990, 175, 1135)),
                new QueueSlot(2, new PointData(285, 1040), AreaData.of(220, 1034, 350, 1064), AreaData.of(225, 990, 345, 1135)),
                new QueueSlot(3, new PointData(450, 1040), AreaData.of(385, 1034, 515, 1064), AreaData.of(390, 990, 510, 1135)),
                new QueueSlot(4, new PointData(610, 1040), AreaData.of(545, 1034, 675, 1064), AreaData.of(550, 990, 670, 1135)),
        };
    }

    static boolean isDispatchAllEnabled(BufferedImage frame) {
        int blue = countMatching(frame, PRIMARY_ACTION_BUTTON, JourneyOfLightLayout::isAssembleBlue);
        int grey = countMatching(frame, PRIMARY_ACTION_BUTTON, GameColors::isArenaChallengeGrey);
        return blue >= BLUE_ENABLED_MIN && blue > grey * 2;
    }

    /**
     * Ready expedition chests replace Dispatch All with green Claim All on the
     * same left control. Grey waiting and blue dispatch must not match.
     */
    static boolean isClaimAllEnabled(BufferedImage frame) {
        int green = countMatching(frame, PRIMARY_ACTION_BUTTON, GameColors::isIntelClaimGreen);
        int blue = countMatching(frame, PRIMARY_ACTION_BUTTON, JourneyOfLightLayout::isAssembleBlue);
        int grey = countMatching(frame, PRIMARY_ACTION_BUTTON, GameColors::isArenaChallengeGrey);
        return green >= GREEN_ENABLED_MIN && green > blue && green > grey * 2;
    }

    static boolean isAssembleEnabled(BufferedImage frame, AreaData button) {
        int blue = countMatching(frame, button, JourneyOfLightLayout::isAssembleBlue);
        int grey = countMatching(frame, button, GameColors::isArenaChallengeGrey);
        return blue >= BLUE_ENABLED_MIN && blue > grey * 2;
    }

    /** Vivid Assemble / Dispatch fill; excludes pale card chrome and grey disabled controls. */
    static boolean isAssembleBlue(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return blue > 180
                && green > 110
                && green < 210
                && red < 130
                && blue > red + 60
                && blue > green + 20;
    }

    static Integer parseEmployGemCost(String dialogText) {
        if (dialogText == null || dialogText.isBlank()) {
            return null;
        }
        String compact = dialogText.toLowerCase(Locale.ROOT).replace(" ", "");
        Matcher matcher = GEM_COST.matcher(compact);
        if (!matcher.find()) {
            return null;
        }
        String digits = matcher.group(1).replace(",", "").replace(".", "");
        try {
            return Integer.parseInt(digits);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static final Pattern QUEUE_TIMER = Pattern.compile("\\s*\\d{1,2}:\\d{2}:\\d{2}\\s*");

    /**
     * A running queue always shows a full {@code HH:MM:SS}. Shorter reads such
     * as {@code 1}, {@code 11} or {@code :20:01} come from stray glyphs on idle
     * tiles or clipped digits, and the general duration parser would accept
     * them as seconds or minutes.
     */
    static boolean isQueueTimer(String text) {
        return text != null && QUEUE_TIMER.matcher(text).matches();
    }

    static boolean slotLooksEmployable(String slotText) {
        if (slotText == null || slotText.isBlank()) {
            return false;
        }
        String letters = slotText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return letters.contains("employ") || letters.contains("expeditionteams");
    }

    static boolean slotLooksClaimable(String slotText) {
        if (slotText == null || slotText.isBlank()) {
            return false;
        }
        String letters = slotText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return letters.contains("claim");
    }

    static boolean slotLooksTimed(String slotText) {
        if (slotText == null || slotText.isBlank()) {
            return false;
        }
        String lower = slotText.toLowerCase(Locale.ROOT);
        return lower.contains("finish") || lower.matches(".*\\d.*");
    }

    private static int countMatching(BufferedImage frame, AreaData area, java.util.function.IntPredicate match) {
        if (frame == null || area == null) {
            return 0;
        }
        int count = 0;
        int x1 = Math.max(0, area.topLeft().getX());
        int y1 = Math.max(0, area.topLeft().getY());
        int x2 = Math.min(frame.getWidth() - 1, area.bottomRight().getX());
        int y2 = Math.min(frame.getHeight() - 1, area.bottomRight().getY());
        for (int y = y1; y <= y2; y++) {
            for (int x = x1; x <= x2; x++) {
                if (match.test(frame.getRGB(x, y) & 0xFFFFFF)) {
                    count++;
                }
            }
        }
        return count;
    }

    record QueueSlot(int number, PointData tap, AreaData timerBand, AreaData labelBand) {
    }
}
