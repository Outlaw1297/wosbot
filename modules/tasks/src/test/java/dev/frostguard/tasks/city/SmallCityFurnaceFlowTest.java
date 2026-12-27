package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.city.SmallCityFurnaceFlow.Building;
import dev.frostguard.tasks.city.SmallCityFurnaceFlow.Outcome;
import dev.frostguard.tasks.city.SmallCityFurnaceFlow.Result;

class SmallCityFurnaceFlowTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 27, 0, 0);
    private static final PointData AT = new PointData(600, 1000);
    private static final SmallCityUpgradePage BUILDING_FIRST = new SmallCityUpgradePage(AT, AT, AT, false);
    private static final SmallCityUpgradePage RESOURCES_SHORT = new SmallCityUpgradePage(null, AT, AT, false);
    private static final SmallCityUpgradePage SHORT_BUT_BLUE = new SmallCityUpgradePage(null, AT, AT, true);
    private static final SmallCityUpgradePage GREY_WITHOUT_REASON = new SmallCityUpgradePage(null, null, AT, false);
    private static final SmallCityUpgradePage MET = new SmallCityUpgradePage(null, null, AT, true);

    @Test
    void metRequirementsStartTheFurnaceAndWaitForIt() {
        ScriptedUi ui = new ScriptedUi(MET);
        Result result = SmallCityFurnaceFlow.run(ui);
        assertEquals(Outcome.STARTED, result.outcome());
        assertEquals(NOW.plusMinutes(141), result.nextVisit(NOW));
        assertEquals(List.of("open", "start"), ui.steps);
    }

    @Test
    void aMissingBuildingIsUpgradedInsteadOfTheFurnace() {
        ScriptedUi ui = new ScriptedUi(BUILDING_FIRST, RESOURCES_SHORT, MET);
        assertEquals(Outcome.STARTED, SmallCityFurnaceFlow.run(ui).outcome());
        assertEquals(List.of("open", "building", "refill", "start"), ui.steps);
    }

    @Test
    void aBlueUpgradeIsNotTappedWhileAResourceIsShort() {
        ScriptedUi ui = new ScriptedUi(SHORT_BUT_BLUE);
        ui.refill = RepeatedResourceReplenishmentFlow.Outcome.REPLENISH_DISABLED;
        Result result = SmallCityFurnaceFlow.run(ui);
        assertEquals(Outcome.RESOURCE_SHORTFALL, result.outcome());
        assertEquals(NOW.plusHours(2), result.nextVisit(NOW));
        assertEquals(List.of("open", "refill"), ui.steps);
    }

    @Test
    void aBusyBuildingIsLeftAloneAndCheckedAgain() {
        ScriptedUi ui = new ScriptedUi(BUILDING_FIRST);
        ui.building = Building.BUSY;
        Result result = SmallCityFurnaceFlow.run(ui);
        assertEquals(Outcome.BUILDING_BUSY, result.outcome());
        assertEquals(NOW.plusMinutes(30), result.nextVisit(NOW));
    }

    @Test
    void anUpgradeThatDoesNotReturnToTheCityIsNotRecordedAsStarted() {
        ScriptedUi ui = new ScriptedUi(MET);
        ui.cityReturns = false;
        Result result = SmallCityFurnaceFlow.run(ui);
        assertEquals(Outcome.NOT_CONFIRMED, result.outcome());
        assertTrue(result.outcome().isUnknown());
        assertEquals(NOW.plusMinutes(30), result.nextVisit(NOW));
    }

    @Test
    void unknownScreensStopWithoutTappingUpgrade() {
        ScriptedUi unreachable = new ScriptedUi(MET);
        unreachable.furnaceOpens = false;
        assertUnknown(Outcome.FURNACE_NOT_REACHED, unreachable);
        assertUnknown(Outcome.NOT_RECOGNIZED, new ScriptedUi(GREY_WITHOUT_REASON));
        assertUnknown(Outcome.NOT_RECOGNIZED, new ScriptedUi());

        ScriptedUi unclearRefill = new ScriptedUi(RESOURCES_SHORT, MET);
        unclearRefill.refill = RepeatedResourceReplenishmentFlow.Outcome.REPLENISH_BUTTON_MISSING;
        assertUnknown(Outcome.NOT_RECOGNIZED, unclearRefill);

        ScriptedUi unknownBuilding = new ScriptedUi(BUILDING_FIRST, MET);
        unknownBuilding.building = Building.NOT_RECOGNIZED;
        assertUnknown(Outcome.NOT_RECOGNIZED, unknownBuilding);
    }

    @Test
    void repeatedPagesEndTheVisit() {
        SmallCityUpgradePage[] buildings = new SmallCityUpgradePage[20];
        Arrays.fill(buildings, BUILDING_FIRST);
        assertUnknown(Outcome.NOT_RECOGNIZED, new ScriptedUi(buildings));

        SmallCityUpgradePage[] shortages = new SmallCityUpgradePage[20];
        Arrays.fill(shortages, RESOURCES_SHORT);
        assertUnknown(Outcome.NOT_RECOGNIZED, new ScriptedUi(shortages));
    }

    @Test
    void anUnreadDurationUsesTheFallbackTime() {
        ScriptedUi ui = new ScriptedUi(MET);
        ui.duration = null;
        assertEquals(NOW.plusMinutes(60), SmallCityFurnaceFlow.run(ui).nextVisit(NOW));
    }

    private static void assertUnknown(Outcome expected, ScriptedUi ui) {
        Result result = SmallCityFurnaceFlow.run(ui);
        assertEquals(expected, result.outcome());
        assertTrue(result.outcome().isUnknown());
        assertTrue(!ui.steps.contains("start"), ui.steps.toString());
        assertEquals(NOW.plusMinutes(30), result.nextVisit(NOW));
    }

    private static final class ScriptedUi implements SmallCityFurnaceFlow.Ui {
        private final Deque<SmallCityUpgradePage> pages;
        private final List<String> steps = new ArrayList<>();
        private boolean furnaceOpens = true;
        private boolean cityReturns = true;
        private Building building = Building.PAGE_OPENED;
        private RepeatedResourceReplenishmentFlow.Outcome refill = RepeatedResourceReplenishmentFlow.Outcome.READY;
        private Duration duration = Duration.ofMinutes(141);

        private ScriptedUi(SmallCityUpgradePage... pages) {
            this.pages = new ArrayDeque<>(Arrays.asList(pages));
        }

        @Override
        public boolean openFurnaceRequirements() {
            steps.add("open");
            return furnaceOpens;
        }

        @Override
        public SmallCityUpgradePage readPage() {
            return pages.poll();
        }

        @Override
        public Building openRequiredBuilding(PointData go) {
            steps.add("building");
            return building;
        }

        @Override
        public RepeatedResourceReplenishmentFlow.Result replenish() {
            steps.add("refill");
            return new RepeatedResourceReplenishmentFlow.Result(refill, 1);
        }

        @Override
        public Duration readDuration(SmallCityUpgradePage page) {
            return duration;
        }

        @Override
        public boolean start(SmallCityUpgradePage page) {
            steps.add("start");
            return cityReturns;
        }
    }
}
