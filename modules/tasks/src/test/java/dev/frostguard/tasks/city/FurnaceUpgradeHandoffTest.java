package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class FurnaceUpgradeHandoffTest {

    @Test
    void aStartedFurnaceDoesNotContinueToOtherBuildings() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.STARTED,
                FurnaceUpgradeHandoff.decide(true, true, false));
        assertEquals(FurnaceUpgradeHandoff.Outcome.STARTED,
                FurnaceUpgradeHandoff.decide(true, false, false));
    }

    @Test
    void aFreeQueueUsesTheLeftSidebarWhenTheFurnaceCannotBeBuilt() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.SIDEBAR,
                FurnaceUpgradeHandoff.decide(false, true, false));
    }

    @Test
    void aBusyQueueWaitsWithoutCheckingTheFurnaceOrOtherBuildings() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.WAIT,
                FurnaceUpgradeHandoff.decide(false, false, false));
    }

    @Test
    void unreadableQueuesContinueWithTheLeftSidebarInsteadOfDeferringTheVisit() {
        assertEquals(FurnaceUpgradeHandoff.Outcome.SIDEBAR,
                FurnaceUpgradeHandoff.decide(false, false, true));
    }
}
