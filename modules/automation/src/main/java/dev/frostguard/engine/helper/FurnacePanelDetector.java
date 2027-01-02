package dev.frostguard.engine.helper;

import java.util.List;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.nav.CommonGameAreas;

/** Identifies the Furnace detail entry, never the final upgrade confirmation. */
public final class FurnacePanelDetector {
    // The game's tutorial hand can cover the orange button and lower its template score.
    // The independent Furnace title and tight button region still gate this match.
    public static final int THRESHOLD = 70;

    private FurnacePanelDetector() {}

    @FunctionalInterface
    public interface Matcher {
        ImageSearchResultData locate(TemplatesEnum template, AreaData area, int threshold);

        /** Single-hit search is enough for most rows. Research Center overrides this to see both buildings. */
        default List<ImageSearchResultData> locateAll(TemplatesEnum template, AreaData area, int threshold) {
            ImageSearchResultData hit = locate(template, area, threshold);
            return hit != null && hit.isFound() ? List.of(hit) : List.of();
        }
    }

    /** Both controls must be evaluated against the same captured frame. */
    public static Evidence inspect(Matcher matcher) {
        ImageSearchResultData title = matcher.locate(TemplatesEnum.FURNACE_PANEL_TITLE,
                CommonGameAreas.FURNACE_PANEL_TITLE, THRESHOLD);
        ImageSearchResultData upgrade = title.isFound()
                ? matcher.locate(TemplatesEnum.FURNACE_PANEL_UPGRADE,
                        CommonGameAreas.FURNACE_PANEL_UPGRADE, THRESHOLD)
                : null;
        return new Evidence(title, upgrade);
    }

    public record Evidence(ImageSearchResultData title, ImageSearchResultData upgrade) {
        /** Busy "Upgrading" panels place the Furnace title above the idle entry band. */
        private static final int BUSY_TITLE_MAX_Y = 580;

        public boolean panelVisible() {
            return title.isFound();
        }

        public boolean actionable() {
            return panelVisible() && upgrade != null && upgrade.hasMatchedArea();
        }

        /**
         * True for the busy detail panel that shows Finish / Construction Speedup
         * instead of the orange Upgrade entry. Title near y=510 is the measured
         * busy layout; idle entry titles sit near y=706.
         */
        public boolean busyDetail() {
            return panelVisible()
                    && !actionable()
                    && title.getPoint() != null
                    && title.getPoint().getY() <= BUSY_TITLE_MAX_Y;
        }

        @Override
        public String toString() {
            return "Furnace threshold=" + THRESHOLD + " title=" + title
                    + " upgrade=" + (upgrade == null ? "not-searched" : upgrade)
                    + " busyDetail=" + busyDetail();
        }
    }
}
