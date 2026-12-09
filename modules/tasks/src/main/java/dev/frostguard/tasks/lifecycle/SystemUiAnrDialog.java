package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/** Android "System UI isn't responding" with Close app / Wait. */
final class SystemUiAnrDialog {

    static final PointData TITLE_TOP_LEFT = new PointData(120, 520);
    static final PointData TITLE_BOTTOM_RIGHT = new PointData(600, 660);
    static final PointData CLOSE_TOP_LEFT = new PointData(100, 600);
    static final PointData CLOSE_BOTTOM_RIGHT = new PointData(400, 760);
    static final int PATTERN_THRESHOLD = 80;

    private SystemUiAnrDialog() {
    }

    record Evidence(ImageSearchResultData title, ImageSearchResultData closeApp) {
        boolean detected() {
            return title != null && title.isFound() && closeApp != null && closeApp.isFound();
        }
    }

    static Evidence inspect(RawImageData frame) {
        if (frame == null) {
            return new Evidence(ImageSearchResultData.miss(), ImageSearchResultData.miss());
        }
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_SYSTEM_UI_NOT_RESPONDING.getTemplate(),
                TITLE_TOP_LEFT,
                TITLE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData close = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_SYSTEM_UI_CLOSE_APP.getTemplate(),
                CLOSE_TOP_LEFT,
                CLOSE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(title, close);
    }

    static Evidence inspect(byte[] frameBytes) {
        if (frameBytes == null || frameBytes.length == 0) {
            return new Evidence(ImageSearchResultData.miss(), ImageSearchResultData.miss());
        }
        ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_SYSTEM_UI_NOT_RESPONDING.getTemplate(),
                TITLE_TOP_LEFT,
                TITLE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        ImageSearchResultData close = OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_SYSTEM_UI_CLOSE_APP.getTemplate(),
                CLOSE_TOP_LEFT,
                CLOSE_BOTTOM_RIGHT,
                PATTERN_THRESHOLD);
        return new Evidence(title, close);
    }
}
