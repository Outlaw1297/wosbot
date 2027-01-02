package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.NavigationHelper.BuildingDestination;
import dev.frostguard.engine.schedule.LaunchPoint;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildingNavigationTest {

    private static final AccountDescriptor PROFILE =
            new AccountDescriptor(999L, "Synthetic building navigation", "review", true, 0L, 0L);

    @Test
    void opensBakeryAndLeavesItUnfocused() {
        RecordingNavigation navigation = new RecordingNavigation(true);

        assertTrue(navigation.navigateToBuilding(BuildingDestination.BAKERY));
        assertEquals(List.of("home", "survivor", "survivor-settle", "reset-bakery", "wait", "entry:BAKERY", "wait",
                "go:BAKERY", "wait", "unfocus:BAKERY", "wait", "city-anchor"), navigation.actions);
    }

    @Test
    void resetsTheSurvivorListBeforeBakeryAfterFarmNavigation() {
        RecordingNavigation navigation = new RecordingNavigation(true);

        assertTrue(navigation.navigateToBuilding(BuildingDestination.FARM));
        assertTrue(navigation.navigateToBuilding(BuildingDestination.BAKERY));
        assertEquals(List.of("home", "survivor", "survivor-settle", "farm-ocr", "scroll-farm", "wait", "farm-ocr",
                "entry:FARM", "wait", "go:FARM", "wait", "unfocus:FARM", "wait", "city-anchor",
                "home", "survivor", "survivor-settle", "reset-bakery", "wait", "entry:BAKERY", "wait",
                "go:BAKERY", "wait", "unfocus:BAKERY", "wait", "city-anchor"), navigation.actions);
    }

    @Test
    void opensFarmWithoutScrollingWhenTheEntryIsAlreadyVisible() {
        RecordingNavigation navigation = new RecordingNavigation(true);
        navigation.farmAlreadyVisible = true;

        assertTrue(navigation.navigateToBuilding(BuildingDestination.FARM));
        assertEquals(List.of("home", "survivor", "survivor-settle", "farm-ocr",
                "entry:FARM", "wait", "go:FARM", "wait", "unfocus:FARM", "wait", "city-anchor"),
                navigation.actions);
    }

    @Test
    void scrollsAndConfirmsFarmBeforeOpeningIt() {
        RecordingNavigation navigation = new RecordingNavigation(true);

        assertTrue(navigation.navigateToBuilding(BuildingDestination.FARM));
        assertEquals(List.of("home", "survivor", "survivor-settle", "farm-ocr", "scroll-farm", "wait", "farm-ocr",
                "entry:FARM", "wait", "go:FARM", "wait", "unfocus:FARM", "wait", "city-anchor"),
                navigation.actions);
    }

    @Test
    void closesSurvivorStatusAndStopsWhenFarmCannotBeConfirmed() {
        RecordingNavigation navigation = new RecordingNavigation(false);

        assertFalse(navigation.navigateToBuilding(BuildingDestination.FARM));
        assertEquals(List.of("home", "survivor", "survivor-settle", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr",
                "snapshot:farm-entry-missing", "back"), navigation.actions);
    }

    @Test
    void skipsTheSnapshotWhenAnOptionalFarmIsMissing() {
        RecordingNavigation navigation = new RecordingNavigation(false);

        assertFalse(navigation.navigateToBuilding(BuildingDestination.FARM, false));
        assertEquals(List.of("home", "survivor", "survivor-settle", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr",
                "scroll-farm", "wait", "farm-ocr", "back"),
                navigation.actions);
    }

    @Test
    void pressesBackOnceWhenTheCityStaysCoveredAfterUnfocusing() {
        RecordingNavigation navigation = new RecordingNavigation(true);
        navigation.coveredChecks = 2;

        assertTrue(navigation.navigateToBuilding(BuildingDestination.BAKERY));
        assertEquals(List.of("unfocus:BAKERY", "wait", "city-anchor", "wait", "city-anchor", "back", "wait"),
                navigation.actions.subList(9, navigation.actions.size()));
    }

    @Test
    void doesNotPressBackWhenTheCityAnchorSettlesLate() {
        RecordingNavigation navigation = new RecordingNavigation(true);
        navigation.coveredChecks = 1;

        assertTrue(navigation.navigateToBuilding(BuildingDestination.BAKERY));
        assertEquals(List.of("unfocus:BAKERY", "wait", "city-anchor", "wait", "city-anchor"),
                navigation.actions.subList(9, navigation.actions.size()));
    }

    @Test
    void pansTheCityFromTheBakeryUntilTheFarmRewardIsInView() {
        RecordingNavigation navigation = new RecordingNavigation(true);
        navigation.farmAnchors.add(ImageSearchResultData.hit(65, 757, 98));
        navigation.farmAnchors.add(ImageSearchResultData.hit(300, 600, 98));

        assertEquals(new PointData(300, 600), navigation.panToFarmFromBakery());
        assertEquals(List.of("home", "farm-anchor", "pan", "farm-anchor"), navigation.actions);
    }

    @Test
    void doesNotPanWhenTheFarmIsNotBesideTheBakery() {
        RecordingNavigation navigation = new RecordingNavigation(true);

        assertNull(navigation.panToFarmFromBakery());
        assertEquals(List.of("home", "farm-anchor"), navigation.actions);
    }

    @Test
    void stopsPanningAfterTheBound() {
        RecordingNavigation navigation = new RecordingNavigation(true);
        for (int i = 0; i < 4; i++) {
            navigation.farmAnchors.add(ImageSearchResultData.hit(65, 757, 98));
        }

        assertNull(navigation.panToFarmFromBakery());
        assertEquals(3, navigation.actions.stream().filter("pan"::equals).count());
    }

    private static final class RecordingNavigation extends NavigationHelper {
        private final List<ImageSearchResultData> farmAnchors = new ArrayList<>();

        @Override
        ImageSearchResultData locateFarmAnchor() {
            actions.add("farm-anchor");
            return farmAnchors.isEmpty() ? ImageSearchResultData.miss() : farmAnchors.remove(0);
        }

        @Override
        void panCity(PointData from, PointData to) {
            actions.add("pan");
        }

        @Override
        void waitForFarmPan() {
        }

        private final boolean farmVisible;
        private final List<String> actions = new ArrayList<>();
        private int coveredChecks;
        private boolean farmAlreadyVisible;

        @Override
        boolean isCityAnchorVisible() {
            actions.add("city-anchor");
            return coveredChecks-- <= 0;
        }

        @Override
        String retainDiagnosticSnapshot(String activity, String type) {
            assertEquals("buildingnavigation", activity);
            actions.add("snapshot:" + type);
            return "snapshot=test";
        }

        private RecordingNavigation(boolean farmVisible) {
            super(null, "review", PROFILE);
            this.farmVisible = farmVisible;
        }

        @Override
        public void ensureCorrectScreenLocation(LaunchPoint target) {
            assertEquals(LaunchPoint.HOME, target);
            actions.add("home");
        }

        @Override
        void tapSurvivorStatusEntry() {
            actions.add("survivor");
        }

        @Override
        void swipeToFarmEntry() {
            actions.add("scroll-farm");
        }

        @Override
        void swipeToBakeryEntry() {
            actions.add("reset-bakery");
        }

        @Override
        boolean isFarmEntryVisible() {
            actions.add("farm-ocr");
            if (farmAlreadyVisible) {
                return true;
            }
            return farmVisible && actions.stream().anyMatch("scroll-farm"::equals);
        }

        @Override
        void tapBuildingEntry(BuildingDestination destination) {
            actions.add("entry:" + destination.name());
        }

        @Override
        void tapBuildingGo(BuildingDestination destination) {
            actions.add("go:" + destination.name());
        }

        @Override
        void tapBuildingUnfocusArea(BuildingDestination destination) {
            actions.add("unfocus:" + destination.name());
        }

        @Override
        void pressBackFromSurvivorStatus() {
            actions.add("back");
        }

        @Override
        void waitForBuildingTransition() {
            actions.add("wait");
        }

        @Override
        void waitForSurvivorStatusOpen() {
            actions.add("survivor-settle");
        }
    }
}
