package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.nav.CommonGameAreas;
import java.time.Duration;
import java.util.List;
import java.util.Locale;

/**
 * A Building Queue row that may hold a troop camp upgrade.
 *
 * <p>When Training sees a camp row read "Upgrading", the same sidebar shows
 * the camp's construction countdown in one of the two Building Queue rows.
 * A row counts only when its own title names that camp, so a scrolled sidebar
 * or another building's timer is never taken as the camp's.
 */
record CampUpgradeRow(AreaData title, AreaData timer) {

    /** Lets the camp's training row flip from Upgrading before Training looks again. */
    static final Duration SETTLE = Duration.ofMinutes(1);

    static final List<CampUpgradeRow> ROWS = List.of(
            new CampUpgradeRow(CommonGameAreas.BUILDING_QUEUE_1_TITLE, CommonGameAreas.BUILDING_QUEUE_1_TIMER),
            new CampUpgradeRow(CommonGameAreas.BUILDING_QUEUE_2_TITLE, CommonGameAreas.BUILDING_QUEUE_2_TIMER));

    /** True when an OCR'd row title such as "Infantry Camp Upgrading" names the given troop's camp. */
    static boolean titleNamesCamp(String title, String troopName) {
        if (title == null || troopName == null) {
            return false;
        }
        String text = title.toLowerCase(Locale.ROOT);
        return text.contains(troopName.toLowerCase(Locale.ROOT)) && text.contains("camp");
    }

    /** True when an OCR'd row title is "Research Center Upgrading". */
    static boolean titleNamesResearchCenter(String title) {
        if (title == null) {
            return false;
        }
        String text = title.toLowerCase(Locale.ROOT);
        return text.contains("research") && text.contains("center");
    }
}
