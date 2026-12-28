package dev.frostguard.tasks.exploration;

import java.awt.image.BufferedImage;
import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.color.PixelStats;

/** Evidence for the Idle and Auto controls on the Tundra Trek screen. */
final class TundraTrekControls {

    static final AreaData IDLE_LOCK = AreaData.of(660, 1135, 705, 1185);
    static final AreaData AUTO_LOCK = AreaData.of(660, 1195, 705, 1245);
    static final AreaData SKIP = AreaData.of(500, 1150, 720, 1280);
    static final AreaData CONFIRM_FILL = AreaData.of(220, 830, 490, 890);
    static final AreaData AUTO_DIALOG_TEXT = AreaData.of(60, 280, 660, 790);
    static final int THRESHOLD = 90;

    private static final double MIN_CONFIRM_FILL = 0.4;

    interface Matcher {
        ImageSearchResultData locate(TemplatesEnum template, AreaData area);
    }

    record Locks(boolean idle, boolean auto, boolean eventOpen) {
        boolean blocksAll() {
            return idle && auto;
        }
    }

    private TundraTrekControls() {
    }

    static Locks locks(Matcher matcher) {
        boolean idle = matcher.locate(TemplatesEnum.TUNDRA_TREK_LOCKED, IDLE_LOCK).isFound();
        boolean auto = matcher.locate(TemplatesEnum.TUNDRA_TREK_LOCKED, AUTO_LOCK).isFound();
        // An open trek event puts Skip over the Auto control.
        boolean eventOpen = matcher.locate(TemplatesEnum.TUNDRA_TREK_SKIP_BUTTON, SKIP).isFound();
        return new Locks(idle, auto, eventOpen);
    }

    static boolean hasConfirmFill(BufferedImage frame) {
        if (frame == null) {
            return false;
        }
        int area = (CONFIRM_FILL.bottomRight().getX() - CONFIRM_FILL.topLeft().getX() + 1)
                * (CONFIRM_FILL.bottomRight().getY() - CONFIRM_FILL.topLeft().getY() + 1);
        return PixelStats.count(frame, CONFIRM_FILL, TundraTrekControls::isConfirmBlue) >= area * MIN_CONFIRM_FILL;
    }

    static boolean isAutoDialogText(String text) {
        if (text == null) {
            return false;
        }
        String lower = text.toLowerCase(Locale.ROOT);
        return lower.contains("auto-manage") || lower.contains("auto manage")
                || lower.contains("auto trek") || lower.contains("mini-game") || lower.contains("mini game");
    }

    private static boolean isConfirmBlue(int rgb) {
        int red = (rgb >> 16) & 0xFF;
        int green = (rgb >> 8) & 0xFF;
        int blue = rgb & 0xFF;
        return blue > 220 && green > 120 && green < 210 && red < 140 && blue - red > 90;
    }
}
