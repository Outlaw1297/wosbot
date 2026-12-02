package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FurnaceUpgradeHandoffTest {

    @Test
    void aStartedFurnaceDoesNotContinueToOtherBuildings() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.STARTED,
                FurnaceUpgradeHandoff.decide(true, true));
        assertEquals(FurnaceUpgradeHandoff.Outcome.STARTED,
                FurnaceUpgradeHandoff.decide(true, false));
    }

    @Test
    void aFreeQueueUsesTheLeftSidebarWhenTheFurnaceCannotBeBuilt() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.SIDEBAR,
                FurnaceUpgradeHandoff.decide(false, true));
    }

    @Test
    void aBusyQueueWaitsWithoutCheckingTheFurnaceOrOtherBuildings() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.WAIT,
                FurnaceUpgradeHandoff.decide(false, false));
    }
}
