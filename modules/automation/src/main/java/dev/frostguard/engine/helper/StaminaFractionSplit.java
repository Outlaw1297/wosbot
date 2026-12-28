package dev.frostguard.engine.helper;

import java.awt.image.BufferedImage;
import java.util.regex.Pattern;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Fallback read of the Obtain more stamina fraction. OCR sometimes reads a 7
 * as a slash, as in {@code 2,/65/200}. Splitting the fraction at its slash lets
 * each side be read as digits only.
 */
final class StaminaFractionSplit {

    private static final Pattern NUMERATOR = Pattern.compile("[0-9]+|[1-9][0-9]{0,2}(?:,[0-9]{3})+");
    private static final int DENOMINATOR_OFFSET = 6;
    private static final String CAP = "200";

    private StaminaFractionSplit() {
    }

    /** Current stamina, or null when the split read is not a clean {@code N/200}. */
    static Integer read(RawImageData frame) {
        if (frame == null) {
            return null;
        }
        AreaData area = CommonGameAreas.STAMINA_OCR_AREA;
        int slash;
        try {
            slash = slashX(ImageConverter.toBufferedImage(frame));
        } catch (RuntimeException unusableFrame) {
            return null;
        }
        if (slash < 0) {
            return null;
        }
        try {
            String denominator = OcrEngine.recognizeText(frame,
                    new PointData(slash + DENOMINATOR_OFFSET, area.topLeft().getY()), area.bottomRight(),
                    LeftMenuTextSettings.WHITE_ONLY_NUMBERS);
            if (denominator == null || !CAP.equals(denominator.strip())) {
                return null;
            }
            PointData end = new PointData(slash - 1, area.bottomRight().getY());
            Integer isolated = parseNumerator(OcrEngine.recognizeText(frame, area.topLeft(), end,
                    CommonOCRSettings.HUD_STAMINA_NUMERATOR_SETTINGS));
            if (isolated == null) {
                return null;
            }
            Integer raw = parseNumerator(OcrEngine.recognizeText(frame, area.topLeft(), end,
                    CommonOCRSettings.HUD_STAMINA_NUMERATOR_RAW_SETTINGS));
            return isolated.equals(raw) ? isolated : null;
        } catch (OcrException failure) {
            return null;
        }
    }

    static Integer parseNumerator(String text) {
        if (text == null || !NUMERATOR.matcher(text.strip()).matches()) {
            return null;
        }
        try {
            return Integer.parseInt(text.strip().replace(",", ""));
        } catch (NumberFormatException overflow) {
            return null;
        }
    }

    /** The slash is the rightmost glyph that reaches below the digits; a comma sits to its left. */
    static int slashX(BufferedImage frame) {
        AreaData area = CommonGameAreas.STAMINA_OCR_AREA;
        int y = CommonGameAreas.STAMINA_FRACTION_SLASH_Y;
        if (frame.getWidth() < area.bottomRight().getX() || frame.getHeight() <= y) {
            return -1;
        }
        for (int x = area.bottomRight().getX() - DENOMINATOR_OFFSET - 1; x > area.topLeft().getX(); x--) {
            if (GameColors.isLabelWhite(frame.getRGB(x, y))) {
                return x;
            }
        }
        return -1;
    }
}
