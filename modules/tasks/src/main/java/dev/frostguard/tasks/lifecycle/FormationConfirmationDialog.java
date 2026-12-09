package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Unsaved-formation Confirmation: Exit discards edits; Save and Exit is never used
 * for automation recovery.
 */
public final class FormationConfirmationDialog {

    static final PointData TITLE_TOP_LEFT = new PointData(180, 400);
    static final PointData TITLE_BOTTOM_RIGHT = new PointData(540, 520);
    static final PointData EXIT_TOP_LEFT = new PointData(80, 680);
    static final PointData EXIT_BOTTOM_RIGHT = new PointData(360, 860);
    static final int PATTERN_THRESHOLD = 85;

    private FormationConfirmationDialog() {
    }

    public record Evidence(ImageSearchResultData title, ImageSearchResultData exit) {
        public boolean detected() {
            return title != null && title.isFound() && exit != null && exit.isFound();
        }
    }

    public static Evidence inspect(RawImageData frame) {
        if (frame == null) {
            return new Evidence(ImageSearchResultData.miss(), ImageSearchResultData.miss());
        }
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_FORMATION_CONFIRMATION_TITLE.getTemplate(),
                TITLE_TOP_LEFT,
                TITLE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData exit = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_FORMATION_CONFIRMATION_EXIT.getTemplate(),
                EXIT_TOP_LEFT,
                EXIT_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(title, exit);
    }

    public static Evidence inspect(byte[] frameBytes) {
        if (frameBytes == null || frameBytes.length == 0) {
            return new Evidence(ImageSearchResultData.miss(), ImageSearchResultData.miss());
        }
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_FORMATION_CONFIRMATION_TITLE.getTemplate(),
                TITLE_TOP_LEFT,
                TITLE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData exit = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_FORMATION_CONFIRMATION_EXIT.getTemplate(),
                EXIT_TOP_LEFT,
                EXIT_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(title, exit);
    }
}
