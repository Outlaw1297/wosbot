package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/** LDPlayer / Android home with the "Search games" bar — game is not on screen. */
final class AndroidLauncherScreen {

    static final PointData SEARCH_TOP_LEFT = new PointData(40, 60);
    static final PointData SEARCH_BOTTOM_RIGHT = new PointData(680, 200);
    static final int PATTERN_THRESHOLD = 80;

    private AndroidLauncherScreen() {
    }

    record Evidence(ImageSearchResultData searchGames) {
        boolean detected() {
            return searchGames != null && searchGames.isFound();
        }
    }

    static Evidence inspect(RawImageData frame) {
        if (frame == null) {
            return new Evidence(ImageSearchResultData.miss());
        }
        return new Evidence(OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.GAME_START_ANDROID_LAUNCHER_SEARCH_GAMES.getTemplate(),
                SEARCH_TOP_LEFT,
                SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD));
    }

    static Evidence inspect(byte[] frameBytes) {
        if (frameBytes == null || frameBytes.length == 0) {
            return new Evidence(ImageSearchResultData.miss());
        }
        return new Evidence(OpenCvPatternLocator.locatePattern(
                frameBytes,
                TemplatesEnum.GAME_START_ANDROID_LAUNCHER_SEARCH_GAMES.getTemplate(),
                SEARCH_TOP_LEFT,
                SEARCH_BOTTOM_RIGHT,
                PATTERN_THRESHOLD));
    }
}
