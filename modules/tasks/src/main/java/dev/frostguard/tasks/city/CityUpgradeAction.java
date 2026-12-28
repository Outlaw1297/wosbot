package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.vision.match.WhiteGlyphMatcher;

/**
 * Classifies the selected-building menu from its Details button.
 *
 * <p>Details is always the leftmost button and stays uncovered by the guide hand. Its
 * position fixes the layout, and the next button is Upgrade, Finish, or another action
 * such as Heal or Research. On 1,343 saved menus Details scored at least 97, Finish
 * scored at least 98 where present and at most 63 elsewhere, and the white Upgrade
 * label overlapped its glyphs by at least 0.70 against at most 0.45 for other labels.
 * The guide hand alone proves nothing: it also points at Speedup and Research.
 */
final class CityUpgradeAction {

    static final AreaData DETAILS_SEARCH = AreaData.of(60, 600, 660, 1100);
    static final int DETAILS_THRESHOLD = 85;
    static final int FINISH_THRESHOLD = 85;
    static final int UPGRADE_THRESHOLD = 90;
    static final double UPGRADE_LABEL_THRESHOLD = 0.60;

    private static final int LAYOUT_TOLERANCE = 12;
    private static final int LABEL_LEFT = -42;
    private static final int LABEL_TOP = 50;
    private static final int LABEL_SLACK = 3;

    private static final WhiteGlyphMatcher UPGRADE_LABEL =
            WhiteGlyphMatcher.fromResource("/glyphs/building-upgrade-label.png");

    /** Details position and the offset to the button beside it, measured on 720x1280. */
    private enum Layout {
        FOUR(193, 814, 108, 66),
        THREE(235, 854, 124, 29),
        TWO(300, 880, 118, 0);

        private final int detailsX;
        private final int detailsY;
        private final int offsetX;
        private final int offsetY;

        Layout(int detailsX, int detailsY, int offsetX, int offsetY) {
            this.detailsX = detailsX;
            this.detailsY = detailsY;
            this.offsetX = offsetX;
            this.offsetY = offsetY;
        }

        static Layout at(PointData details) {
            for (Layout layout : values()) {
                if (Math.abs(details.getX() - layout.detailsX) <= LAYOUT_TOLERANCE
                        && Math.abs(details.getY() - layout.detailsY) <= LAYOUT_TOLERANCE) {
                    return layout;
                }
            }
            return null;
        }
    }

    enum State {
        NO_MENU,
        UPGRADE,
        BUSY,
        OTHER
    }

    record Decision(State state, PointData upgrade, String evidence) {
        boolean busy() {
            return state == State.BUSY;
        }

        boolean menuVisible() {
            return state != State.NO_MENU;
        }
    }

    private CityUpgradeAction() {
    }

    /** Both the matcher and {@code frame} must describe the same capture. */
    static Decision inspect(FurnacePanelDetector.Matcher matcher, BufferedImage frame) {
        ImageSearchResultData details = matcher.locate(
                TemplatesEnum.BUILDING_BUTTON_DETAILS, DETAILS_SEARCH, DETAILS_THRESHOLD);
        if (details == null || !details.isFound()) {
            return new Decision(State.NO_MENU, null, "details=" + details);
        }
        PointData anchor = details.getPoint();
        Layout layout = Layout.at(anchor);
        if (layout == null) {
            // A lone Details button, or a menu still animating into place.
            ImageSearchResultData finish = matcher.locate(
                    TemplatesEnum.BUILDING_BUTTON_FINISH, DETAILS_SEARCH, FINISH_THRESHOLD);
            return new Decision(found(finish) ? State.BUSY : State.OTHER, null,
                    "unmeasured layout; details=" + details + "; finish=" + finish);
        }
        PointData slot = new PointData(anchor.getX() + layout.offsetX, anchor.getY() + layout.offsetY);
        AreaData slotArea = AreaData.of(slot.getX() - 40, slot.getY() - 50, slot.getX() + 40, slot.getY() + 40);
        ImageSearchResultData finish = matcher.locate(TemplatesEnum.BUILDING_BUTTON_FINISH, slotArea, FINISH_THRESHOLD);
        if (found(finish)) {
            return new Decision(State.BUSY, null, "details=" + details + "; finish=" + finish);
        }
        double label = UPGRADE_LABEL.score(frame, slot.getX() + LABEL_LEFT, slot.getY() + LABEL_TOP, LABEL_SLACK);
        String evidence = "details=" + details + "; slot=" + slot
                + "; upgradeLabel=" + String.format(Locale.ROOT, "%.2f", label);
        if (label >= UPGRADE_LABEL_THRESHOLD) {
            return new Decision(State.UPGRADE, slot, evidence);
        }
        ImageSearchResultData arrow = matcher.locate(TemplatesEnum.BUILDING_BUTTON_UPGRADE, slotArea, UPGRADE_THRESHOLD);
        evidence += "; arrow=" + arrow;
        return found(arrow)
                ? new Decision(State.UPGRADE, slot, evidence)
                : new Decision(State.OTHER, null, evidence);
    }

    private static boolean found(ImageSearchResultData result) {
        return result != null && result.isFound();
    }
}
