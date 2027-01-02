package dev.frostguard.tasks.city;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;

/**
 * Fire Crystal Tech is a pannable map. Incomplete nodes show n/m badges;
 * finished nodes show MAX. Redeem and Commissions stay on the right overlay.
 */
final class FireCrystalTechScreen {

    // The title ends near x=456. A crop that stops at 430 drops the final h.
    static final AreaData TITLE = AreaData.of(80, 18, 470, 70);
    // Helios Infantry Training sits against the right edge; a 560 crop clips 7/10.
    static final AreaData TREE = AreaData.of(10, 120, 610, 1240);

    record Candidate(PointData tap, String badgeText) {
    }

    private FireCrystalTechScreen() {
    }

    static boolean isOpen(String title) {
        String normalized = title == null ? "" : title.toLowerCase(Locale.ROOT);
        return normalized.contains("war")
                && (normalized.contains("research") || normalized.contains("resear"));
    }

    static List<Candidate> incompleteCandidates(RawImageData frame) {
        List<Candidate> found = new ArrayList<>();
        for (WarAcademyBadgeScanner.Hit hit : WarAcademyBadgeScanner.incompleteHits(frame, TREE)) {
            found.add(new Candidate(hit.tap(), hit.badgeText()));
        }
        return found;
    }
}
