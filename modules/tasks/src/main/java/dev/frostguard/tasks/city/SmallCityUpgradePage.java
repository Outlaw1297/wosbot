package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector;

/**
 * Reads the furnace pages of a city without a left sidebar, measured at furnace 5 to 7.
 *
 * <p>The furnace panel has a blue Upgrade in its header instead of the later orange button. The
 * requirements page lists missing items first: a building row offers Go, a resource row Obtain.
 * The game can keep Upgrade blue while a resource is short, and tapping it then opens Obtain more,
 * so the rows decide before the button colour. The gem-priced Finish is left of x=450 and is never
 * a target.
 *
 * @param go      the Go of the first missing building, or null
 * @param obtain  the Obtain of the first missing resource, or null
 * @param upgrade the Upgrade label
 * @param enabled whether that Upgrade button is blue
 */
record SmallCityUpgradePage(PointData go, PointData obtain, PointData upgrade, boolean enabled) {

    static final AreaData ROWS = AreaData.of(540, 560, 710, 1115);
    static final AreaData CONFIRM = AreaData.of(350, 900, 700, 1255);
    static final int ROW_THRESHOLD = 88;
    /** The grey Upgrade label scored 80, the blue one 94. */
    static final int CONFIRM_THRESHOLD = 75;
    private static final int CONFIRM_MIN_X = 450;
    static final PointData HEADER_UPGRADE = new PointData(622, 720);

    private static final AreaData HEADER = AreaData.of(540, 695, 705, 745);
    private static final int HEADER_MIN_BLUE = 2000;
    private static final int HEADER_TITLE_MIN_Y = 690;
    private static final int BUTTON_HALF_WIDTH = 120;
    private static final int BUTTON_ABOVE_LABEL = 24;
    private static final int BUTTON_BELOW_LABEL = 50;
    private static final int BUTTON_MIN_BLUE = 5000;

    /** True on the furnace panel whose header offers the blue Upgrade. */
    static boolean isFurnacePanel(FurnacePanelDetector.Matcher matcher, BufferedImage frame) {
        ImageSearchResultData title = FurnacePanelDetector.inspect(matcher).title();
        return title.isFound() && title.getPoint().getY() >= HEADER_TITLE_MIN_Y
                && blue(frame, HEADER) >= HEADER_MIN_BLUE;
    }

    /** The requirements page of the furnace or of another building, or null when it is not on screen. */
    static SmallCityUpgradePage read(FurnacePanelDetector.Matcher matcher, BufferedImage frame) {
        ImageSearchResultData label = matcher.locate(
                TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT, CONFIRM, CONFIRM_THRESHOLD);
        if (!label.isFound() || label.getPoint().getX() < CONFIRM_MIN_X) {
            return null;
        }
        PointData upgrade = label.getPoint();
        AreaData button = AreaData.of(upgrade.getX() - BUTTON_HALF_WIDTH + 20, upgrade.getY() - BUTTON_ABOVE_LABEL,
                upgrade.getX() + BUTTON_HALF_WIDTH, upgrade.getY() + BUTTON_BELOW_LABEL);
        return new SmallCityUpgradePage(
                point(matcher.locate(TemplatesEnum.GAME_HOME_CITY_STATUS_GO_BUTTON, ROWS, ROW_THRESHOLD)),
                point(matcher.locate(TemplatesEnum.GAME_HOME_SHORTCUTS_OBTAIN, ROWS, ROW_THRESHOLD)),
                upgrade, blue(frame, button) >= BUTTON_MIN_BLUE);
    }

    /** The duration under the Upgrade label, right of the clock icon. */
    AreaData timer() {
        return AreaData.of(upgrade.getX() - 53, upgrade.getY() + 12, upgrade.getX() + 82, upgrade.getY() + 46);
    }

    private static PointData point(ImageSearchResultData match) {
        return match.isFound() ? match.getPoint() : null;
    }

    private static int blue(BufferedImage frame, AreaData area) {
        int blue = 0;
        int right = Math.min(area.bottomRight().getX(), frame.getWidth());
        int bottom = Math.min(area.bottomRight().getY(), frame.getHeight());
        for (int y = area.topLeft().getY(); y < bottom; y++) {
            for (int x = area.topLeft().getX(); x < right; x++) {
                int rgb = frame.getRGB(x, y);
                if (FurnaceConfirmButton.isEnabledBlue((rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff)) {
                    blue++;
                }
            }
        }
        return blue;
    }
}
