package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.FurnacePanelDetector.Matcher;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Confirmation dialog states that the plain blue Upgrade label match misses. */
final class UpgradeConfirmationEvidence {

    static final AreaData CONFIRM_SEARCH = AreaData.of(350, 900, 700, 1255);

    /** A grey Upgrade label still scores 95 in grayscale; other screens stayed below 60. */
    static final int DISABLED_LABEL_THRESHOLD = 90;
    static final int PREREQUISITE_GO_THRESHOLD = 90;
    static final AreaData PREREQUISITE_GO_SEARCH = AreaData.of(400, 400, 700, 1150);
    private static final int MAX_DISABLED_BLUE_PIXELS = 200;

    /** The guide hand lowers the furnace Upgrade label to 48-63 at its fixed position. */
    static final int COVERED_LABEL_THRESHOLD = 45;
    static final PointData FURNACE_CONFIRM = new PointData(538, 1196);
    static final AreaData FURNACE_CONFIRM_SEARCH = AreaData.of(470, 1170, 606, 1222);
    private static final int MIN_BUTTON_PIXELS = 12_000;
    private static final int MIN_HAND_PIXELS = 1_500;

    private static final AreaData SALE_OFFER_REMAINING = AreaData.of(200, 930, 520, 975);
    private static final OcrSettingsData SALE_OFFER_TEXT = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .build();

    private UpgradeConfirmationEvidence() {
    }

    /** Whether the paid sale offer that can follow an upgrade covers the city. */
    static boolean isSaleOffer(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        try {
            String text = OcrEngine.recognizeText(frame, SALE_OFFER_REMAINING.topLeft(),
                    SALE_OFFER_REMAINING.bottomRight(), SALE_OFFER_TEXT);
            String letters = text == null ? "" : text.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
            return letters.contains("eventremain");
        } catch (OcrException | RuntimeException exception) {
            return false;
        }
    }

    /**
     * The Go button of an unmet prerequisite when Upgrade is greyed out, otherwise null.
     * {@code mono} must match in grayscale on the same capture as {@code color} and {@code frame}.
     */
    static ImageSearchResultData unmetPrerequisite(Matcher color, Matcher mono, BufferedImage frame) {
        ImageSearchResultData go = color.locate(
                TemplatesEnum.GAME_HOME_SHORTCUTS_GO, PREREQUISITE_GO_SEARCH, PREREQUISITE_GO_THRESHOLD);
        if (!found(go)) {
            return null;
        }
        ImageSearchResultData label = mono.locate(
                TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT, CONFIRM_SEARCH, DISABLED_LABEL_THRESHOLD);
        return isDisabled(frame, label) ? go : null;
    }

    static boolean isDisabled(BufferedImage frame, ImageSearchResultData greyLabel) {
        if (frame == null || !found(greyLabel)) {
            return false;
        }
        PointData at = greyLabel.getPoint();
        return count(frame, at.getX() - 120, at.getY() - 20, at.getX() + 120, at.getY() + 50,
                FurnaceConfirmButton::isEnabledBlue) <= MAX_DISABLED_BLUE_PIXELS;
    }

    /**
     * The furnace requirements dialog with the guide hand over an enabled Upgrade button.
     * Only valid after the furnace entry was opened. Returns the weak label match or null.
     */
    static ImageSearchResultData coveredFurnaceConfirm(Matcher color, BufferedImage frame) {
        ImageSearchResultData label = color.locate(
                TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT, FURNACE_CONFIRM_SEARCH, COVERED_LABEL_THRESHOLD);
        if (frame == null || !found(label)) {
            return null;
        }
        PointData at = label.getPoint();
        if (Math.abs(at.getX() - FURNACE_CONFIRM.getX()) > 6 || Math.abs(at.getY() - FURNACE_CONFIRM.getY()) > 6) {
            return null;
        }
        boolean covered = count(frame, 40, 1175, 345, 1245, UpgradeConfirmationEvidence::isFinishYellow) >= MIN_BUTTON_PIXELS
                && count(frame, 380, 1175, 680, 1245, FurnaceConfirmButton::isEnabledBlue) >= MIN_BUTTON_PIXELS
                && count(frame, 520, 1040, 660, 1190, UpgradeConfirmationEvidence::isGuideHand) >= MIN_HAND_PIXELS;
        return covered ? label : null;
    }

    private static boolean found(ImageSearchResultData result) {
        return result != null && result.isFound();
    }

    private interface Pixel {
        boolean matches(int red, int green, int blue);
    }

    private static int count(BufferedImage frame, int left, int top, int right, int bottom, Pixel pixel) {
        int total = 0;
        for (int y = Math.max(0, top); y < Math.min(bottom, frame.getHeight()); y++) {
            for (int x = Math.max(0, left); x < Math.min(right, frame.getWidth()); x++) {
                int rgb = frame.getRGB(x, y);
                if (pixel.matches((rgb >> 16) & 0xFF, (rgb >> 8) & 0xFF, rgb & 0xFF)) {
                    total++;
                }
            }
        }
        return total;
    }

    private static boolean isFinishYellow(int red, int green, int blue) {
        return red > 220 && green > 140 && blue < 100;
    }

    private static boolean isGuideHand(int red, int green, int blue) {
        return red > 150 && red < 230 && green > 100 && green < 180 && blue > 70 && blue < 140
                && red - blue > 50 && red - green > 20 && red - green < 70;
    }
}
