package dev.frostguard.tasks.city;

import java.util.List;
import java.util.Locale;
import java.util.function.BiFunction;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.LeftMenuTextSettings;

/**
 * The snowstorm banner of a small city and the page behind it. While a storm asks for the next
 * furnace level, that row's Go opens the furnace panel wherever the city camera is.
 */
final class SmallCityStormPage {

    static final PointData BANNER = new PointData(140, 197);
    static final AreaData BANNER_TEXT = AreaData.of(65, 172, 265, 204);
    private static final List<AreaData> GO_AREAS =
            List.of(AreaData.of(490, 1000, 665, 1095), AreaData.of(490, 1130, 665, 1230));
    private static final int GO_THRESHOLD = 88;
    private static final List<OcrSettingsData> PRESETS = List.of(
            CommonOCRSettings.BUTTON_LABEL_SETTINGS,
            LeftMenuTextSettings.WHITE_SETTINGS);

    private SmallCityStormPage() {
    }

    static boolean bannerVisible(BiFunction<AreaData, OcrSettingsData, String> ocr) {
        return reads(ocr, BANNER_TEXT, "storm");
    }

    /** The Go of the furnace row, or null when this storm asks for nothing from the furnace. */
    static PointData furnaceGo(FurnacePanelDetector.Matcher matcher, BiFunction<AreaData, OcrSettingsData, String> ocr) {
        for (AreaData area : GO_AREAS) {
            ImageSearchResultData go = matcher.locate(TemplatesEnum.GAME_HOME_CITY_STATUS_GO_BUTTON, area, GO_THRESHOLD);
            if (go.isFound() && reads(ocr, goalText(area), "furnace")) {
                return go.getPoint();
            }
        }
        return null;
    }

    /** First line of the goal; a longer goal wraps to a second line. */
    private static AreaData goalText(AreaData go) {
        int top = go.topLeft().getY() + 18;
        return AreaData.of(160, top, 492, top + 34);
    }

    private static boolean reads(BiFunction<AreaData, OcrSettingsData, String> ocr, AreaData area, String word) {
        for (OcrSettingsData preset : PRESETS) {
            String text = ocr.apply(area, preset);
            if (text != null && text.toLowerCase(Locale.ROOT).contains(word)) {
                return true;
            }
        }
        return false;
    }
}
