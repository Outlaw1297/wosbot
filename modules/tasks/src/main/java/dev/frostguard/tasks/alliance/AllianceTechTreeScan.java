package dev.frostguard.tasks.alliance;

import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.ImageRegionStability;

/** Walks one Alliance Tech tree from its top to its bottom looking for the recommendation. */
final class AllianceTechTreeScan {

    static final AreaData TITLE = AreaData.of(85, 15, 260, 65);
    static final AreaData TREE = AreaData.of(20, 340, 700, 1260);
    // Instant swipes leave this tree where it is, and x=360 runs down the middle column of nodes.
    static final int[] DRAG_COLUMNS = {250, 470};
    static final int DRAG_TOP = 480;
    static final int DRAG_BOTTOM = 1080;
    static final int DRAG_MS = 700;
    static final long SETTLE_MS = 800L;
    static final int MAX_DRAGS = 10;

    interface Host {
        RawImageData capture();

        void swipe(PointData from, PointData to, int durationMs);

        void settle(long millis);

        ImageSearchResultData findRecommendation();

        void debug(String message);
    }

    record Result(ImageSearchResultData recommendation, boolean complete) {
    }

    private AllianceTechTreeScan() {
    }

    static boolean isTechTitle(String text) {
        return text != null && text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").contains("tech");
    }

    static Result scan(Host host, String tree) {
        boolean reachedTop = rewind(host, tree);
        for (int viewport = 1; viewport <= MAX_DRAGS + 1; viewport++) {
            ImageSearchResultData found = host.findRecommendation();
            if (found.isFound()) {
                host.debug("Found the thumbs-up marker in '" + tree + "' at viewport " + viewport + ".");
                return new Result(found, true);
            }
            if (viewport > MAX_DRAGS) {
                break;
            }
            Boolean moved = drag(host, DRAG_BOTTOM, DRAG_TOP);
            if (moved == null) {
                return new Result(found, false);
            }
            if (!moved) {
                host.debug("Reached the bottom of the '" + tree + "' Tech tree after " + viewport + " viewports.");
                return new Result(found, reachedTop);
            }
        }
        host.debug("The '" + tree + "' Tech tree scan ran out of swipes.");
        return new Result(ImageSearchResultData.miss(), false);
    }

    private static boolean rewind(Host host, String tree) {
        for (int drag = 0; drag < MAX_DRAGS; drag++) {
            Boolean moved = drag(host, DRAG_TOP, DRAG_BOTTOM);
            if (moved == null) {
                return false;
            }
            if (!moved) {
                return true;
            }
        }
        host.debug("Could not confirm the top of the '" + tree + "' Tech tree.");
        return false;
    }

    /** Returns whether the tree moved, or null when a frame could not be captured. */
    private static Boolean drag(Host host, int fromY, int toY) {
        RawImageData before = host.capture();
        if (before == null) {
            return null;
        }
        for (int x : DRAG_COLUMNS) {
            host.swipe(new PointData(x, fromY), new PointData(x, toY), DRAG_MS);
            host.settle(SETTLE_MS);
            RawImageData after = host.capture();
            if (after == null) {
                return null;
            }
            if (!ImageRegionStability.unchanged(before, after, TREE)) {
                return true;
            }
        }
        return false;
    }
}
