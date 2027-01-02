package dev.frostguard.engine.helper;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;

/**
 * The selected Research Center title that confirms the city camera is centered
 * before a task taps a neighbouring building at a fixed position.
 */
final class ResearchCenterAnchor {

    static final AreaData TITLE = AreaData.of(270, 528, 490, 562);
    // War Academy sits higher than the Research Center. On the 2027-01-01
    // MainA frames the white title occupied y=392-410.
    static final AreaData WAR_ACADEMY_TITLE = AreaData.of(275, 388, 520, 416);
    private static final OcrSettingsData WAR_ACADEMY_TITLE_OCR = LeftMenuTextSettings.WHITE_SETTINGS;

    private ResearchCenterAnchor() {
    }

    static String readTitle(RawImageData frame) {
        if (frame == null) {
            return "";
        }
        String researchCenter = ocr(frame, TITLE, LeftMenuTextSettings.WHITE_SETTINGS);
        if (isResearchCenter(researchCenter) || isWarAcademy(researchCenter)) {
            return researchCenter;
        }
        String warAcademy = readWarAcademyTitle(frame);
        return isWarAcademy(warAcademy) ? warAcademy : researchCenter;
    }

    static String readWarAcademyTitle(RawImageData frame) {
        if (frame == null) {
            return "";
        }
        return ocr(frame, WAR_ACADEMY_TITLE, WAR_ACADEMY_TITLE_OCR);
    }

    private static String ocr(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text.trim();
        } catch (Exception unreadable) {
            return "";
        }
    }

    static boolean isResearchCenter(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("center") && (normalized.contains("rese") || normalized.contains("search"));
    }

    /** War Academy reuses the Research Center sidebar icon and sits on the row below it. */
    static boolean isWarAcademy(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("war") && (normalized.contains("acad") || normalized.contains("academy"));
    }
}
