package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.util.Locale;

import dev.frostguard.api.domain.AreaData;

/**
 * Visual checks for the selected Infirmary and its Heal Injured panel.
 * A healing Infirmary shows its progress bar higher than an upgrading one.
 */
final class InfirmaryScreen {

    enum Progress {
        HEALING,
        UPGRADING,
        NONE
    }

    static final AreaData PANEL_TITLE = AreaData.of(90, 15, 300, 65);
    static final AreaData CONFIRM_LABEL = AreaData.of(500, 1172, 650, 1204);
    static final AreaData BUSY_HEAL_CAPTION = AreaData.of(470, 860, 590, 890);

    private static final AreaData HEALING_BAR_END = AreaData.of(440, 638, 446, 652);
    private static final AreaData UPGRADE_BAR_END = AreaData.of(440, 662, 446, 676);
    private static final int MIN_BAR_PIXELS = 40;

    private InfirmaryScreen() {
    }

    static Progress progress(BufferedImage frame) {
        if (frame == null || frame.getWidth() < 720 || frame.getHeight() < 1280) {
            return Progress.NONE;
        }
        if (barPixels(frame, HEALING_BAR_END) > MIN_BAR_PIXELS) {
            return Progress.HEALING;
        }
        if (barPixels(frame, UPGRADE_BAR_END) > MIN_BAR_PIXELS) {
            return Progress.UPGRADING;
        }
        return Progress.NONE;
    }

    static boolean isPanelTitle(String text) {
        String normalized = letters(text);
        return normalized.contains("injured") || normalized.contains("healinj");
    }

    static boolean isHealLabel(String text) {
        return letters(text).contains("heal");
    }

    private static int barPixels(BufferedImage frame, AreaData area) {
        int count = 0;
        for (int y = area.topLeft().getY(); y < area.bottomRight().getY(); y++) {
            for (int x = area.topLeft().getX(); x < area.bottomRight().getX(); x++) {
                int rgb = frame.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                boolean track = Math.abs(r - 38) <= 10 && Math.abs(g - 42) <= 10 && Math.abs(b - 53) <= 10;
                boolean fill = Math.abs(r - 28) <= 15 && Math.abs(g - 181) <= 20 && Math.abs(b - 56) <= 15;
                if (track || fill) {
                    count++;
                }
            }
        }
        return count;
    }

    private static String letters(String text) {
        return text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
    }
}
