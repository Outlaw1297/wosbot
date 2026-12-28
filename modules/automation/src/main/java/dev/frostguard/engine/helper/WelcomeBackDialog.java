package dev.frostguard.engine.helper;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * The offline-income "Welcome back!" dialog. It can appear a moment after the
 * home screen loads, especially after a character switch.
 */
public final class WelcomeBackDialog {

    static final int PATTERN_THRESHOLD = 90;

    private WelcomeBackDialog() {
    }

    public record Evidence(ImageSearchResultData title, ImageSearchResultData confirm) {
        public boolean detected() {
            return title != null && title.isFound() && confirm != null && confirm.isFound();
        }
    }

    public static Evidence inspect(RawImageData frame) {
        if (frame == null) {
            return new Evidence(ImageSearchResultData.miss(), ImageSearchResultData.miss());
        }
        ImageSearchResultData title = locate(frame, TemplatesEnum.GAME_START_WELCOME_BACK_TITLE,
                CommonGameAreas.WELCOME_BACK_TITLE);
        if (title == null || !title.isFound()) {
            return new Evidence(title, ImageSearchResultData.miss());
        }
        return new Evidence(title, locate(frame, TemplatesEnum.GAME_START_WELCOME_BACK_CONFIRM_BUTTON,
                CommonGameAreas.WELCOME_BACK_CONFIRM));
    }

    private static ImageSearchResultData locate(RawImageData frame, TemplatesEnum template, AreaData area) {
        return OpenCvPatternLocator.locatePattern(frame, template.getTemplate(),
                area.topLeft(), area.bottomRight(), PATTERN_THRESHOLD);
    }
}
