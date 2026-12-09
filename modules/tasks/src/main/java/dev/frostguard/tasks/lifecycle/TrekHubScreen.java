package dev.frostguard.tasks.lifecycle;

import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Frontier/Tundra trek hub. Recovery taps the top-left Back only — never the
 * Frontier tutorial hand.
 */
final class TrekHubScreen {

    static final PointData BACK_TOP_LEFT = new PointData(0, 20);
    static final PointData BACK_BOTTOM_RIGHT = new PointData(120, 140);
    static final int PATTERN_THRESHOLD = 80;

    private TrekHubScreen() {
    }

    record Evidence(ImageSearchResultData backArrow, String ocrHint) {
        boolean detected() {
            if (backArrow == null || !backArrow.isFound()) {
                return false;
            }
            String normalized = ocrHint == null ? "" : ocrHint.toLowerCase(Locale.ROOT);
            return normalized.contains("trek")
                    || normalized.contains("frontier")
                    || normalized.contains("tundra")
                    || normalized.contains("wayfarer");
        }
    }

    static Evidence inspect(RawImageData frame, String pathSignOcr) {
        if (frame == null) {
            return new Evidence(ImageSearchResultData.miss(), pathSignOcr);
        }
        ImageSearchResultData back = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_TREK_HUB_BACK_ARROW.getTemplate(),
                BACK_TOP_LEFT,
                BACK_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(back, pathSignOcr);
    }

    static Evidence inspect(byte[] frameBytes, String pathSignOcr) {
        if (frameBytes == null || frameBytes.length == 0) {
            return new Evidence(ImageSearchResultData.miss(), pathSignOcr);
        }
        ImageSearchResultData back = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_TREK_HUB_BACK_ARROW.getTemplate(),
                BACK_TOP_LEFT,
                BACK_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(back, pathSignOcr);
    }
}
