package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;
import java.time.Duration;

/**
 * A training camp row in the City sidebar, located only by its left icon.
 *
 * <p>The sidebar keeps its scroll position between visits, and hidden completed
 * rows move the remaining rows up, so camp rows have no fixed position. On the
 * 2026-12-09 frame neither the Lancer nor the Marksman row is visible, yet the
 * former fixed boxes (y 636-664 and 708-739) both read a research row's "Idle".
 * A row whose icon is not visible is therefore unknown, never read from a fixed box.
 */
final class TrainingSidebarRow {

    /** Same confidence the sidebar navigator uses for row icons. */
    static final double ICON_THRESHOLD = 85;

    static final AreaData ICON_COLUMN = CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN;

    private static final int TEXT_LEFT_X = 161;
    private static final int TEXT_RIGHT_X = 289;
    /**
     * The row name sits above the icon center and the state or timer below it.
     * The orange "Upgrading" descenders reach 26 px below the icon center; a box
     * ending at 25 px cut the g tails and OCR read "Uparading" (2026-12-16 frame).
     */
    private static final int TEXT_ABOVE_ICON_CENTER = 15;
    private static final int TEXT_BELOW_ICON_CENTER = 28;
    private static final int FRAME_MAX_Y = 1279;

    private TrainingSidebarRow() {
    }

    /**
     * Returns the row's name-and-state box for a found icon, or {@code null} when
     * the icon was not found. Callers treat {@code null} as an unknown queue.
     */
    static AreaData textArea(ImageSearchResultData icon) {
        if (icon == null || !icon.isFound() || icon.getPoint() == null) {
            return null;
        }
        PointData center = icon.getPoint();
        return new AreaData(
                new PointData(TEXT_LEFT_X, Math.max(0, center.getY() - TEXT_ABOVE_ICON_CENTER)),
                new PointData(TEXT_RIGHT_X, Math.min(FRAME_MAX_Y, center.getY() + TEXT_BELOW_ICON_CENTER)));
    }

    /**
     * Remaining training time, or {@code null} when the text is not a complete countdown.
     * Camp rows share the Building Queue countdown style, where the progress bar can
     * hide one colon, e.g. 05:4422 for 05:44:22.
     */
    static Duration timer(String ocrText) {
        return BuildingQueueTimer.parse(ocrText);
    }
}
