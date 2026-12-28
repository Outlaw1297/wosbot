package dev.frostguard.tasks.pets;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;

/**
 * Closes Pet Adventure overlays until the map's Ally Treasure control shows.
 * A running adventure is one Back from the map and Select Pet is two, so a
 * fixed pair of Backs can leave the map altogether.
 */
final class PetAdventureMapReturn {

    interface Screen {
        ImageSearchResultData locateAllyTreasure();

        void pressBack();
    }

    static final int MAX_BACKS = 2;
    /** The control sits at about (625, 1214); overlays dim it to a score near 43. */
    static final AreaData AREA = AreaData.of(520, 1100, 720, 1280);
    static final int THRESHOLD = 80;

    private PetAdventureMapReturn() {
    }

    /** Returns the Ally Treasure control, or a miss when the map did not come back. */
    static ImageSearchResultData returnToMap(Screen screen) {
        ImageSearchResultData control = screen.locateAllyTreasure();
        for (int back = 0; back < MAX_BACKS && !control.isFound(); back++) {
            screen.pressBack();
            control = screen.locateAllyTreasure();
        }
        return control;
    }
}
