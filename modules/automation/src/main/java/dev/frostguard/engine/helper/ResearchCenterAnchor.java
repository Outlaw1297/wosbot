package dev.frostguard.engine.helper;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;

/**
 * The selected Research Center title that confirms the city camera is centered
 * before a task taps a neighbouring building at a fixed position.
 */
final class ResearchCenterAnchor {

    static final AreaData TITLE = AreaData.of(270, 528, 490, 562);

    private ResearchCenterAnchor() {
    }

    static String readTitle(RawImageData frame) {
        if (frame == null) {
            return "";
        }
        try {
            String text = OcrEngine.recognizeText(frame, TITLE.topLeft(), TITLE.bottomRight(),
                    LeftMenuTextSettings.WHITE_SETTINGS);
            return text == null ? "" : text.trim();
        } catch (Exception unreadable) {
            return "";
        }
    }

    static boolean isResearchCenter(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("center") && (normalized.contains("rese") || normalized.contains("search"));
    }
}
