package dev.frostguard.tasks.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.frostguard.api.domain.PointData;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;

/**
 * Flame Tech is a vertical tree with three troop tabs. Opening it lands on the
 * lower rows, so the tree must be scrolled to the top before scanning.
 * Redeem and Commissions stay on the right overlay.
 */
final class FlameTechScreen {

    enum Tab {
        INFANTRY("Exalted Infantry", AreaData.of(24, 80, 240, 140)),
        LANCER("Exalted Lancer", AreaData.of(250, 80, 470, 140)),
        MARKSMAN("Exalted Marksman", AreaData.of(480, 80, 700, 140));

        private final String label;
        private final AreaData tapArea;

        Tab(String label, AreaData tapArea) {
            this.label = label;
            this.tapArea = tapArea;
        }

        String label() {
            return label;
        }

        AreaData tapArea() {
            return tapArea;
        }
    }

    record Candidate(PointData tap, String badgeText) {
    }

    static final AreaData TREE_TITLE = AreaData.of(20, 80, 700, 140);
    // The default open view is the lower tree. After scrolling to the top, the
    // 4/10 node sits near y=1230, below a 1220 crop.
    static final AreaData TREE = AreaData.of(10, 150, 560, 1265);

    private FlameTechScreen() {
    }

    static boolean isOpen(String tabText) {
        String normalized = tabText == null ? "" : tabText.toLowerCase(Locale.ROOT);
        return normalized.contains("exalted")
                || normalized.contains("infantry")
                || normalized.contains("lancer")
                || normalized.contains("marksman");
    }

    static List<Candidate> incompleteCandidates(RawImageData frame) {
        return incompleteCandidates(frame, null);
    }

    static List<Candidate> incompleteCandidates(RawImageData frame, Tab tab) {
        List<Candidate> found = new ArrayList<>();
        for (WarAcademyBadgeScanner.Hit hit : WarAcademyBadgeScanner.incompleteHits(frame, TREE)) {
            found.add(new Candidate(hit.tap(), hit.badgeText()));
        }
        if (tab != null) {
            for (Candidate named : FlameTechNamedSkills.incomplete(frame, tab)) {
                if (found.stream().noneMatch(existing -> near(existing.tap(), named.tap()))) {
                    found.add(named);
                }
            }
        }
        return found;
    }

    private static boolean near(PointData left, PointData right) {
        return Math.abs(left.getX() - right.getX()) <= 28
                && Math.abs(left.getY() - right.getY()) <= 28;
    }
}
