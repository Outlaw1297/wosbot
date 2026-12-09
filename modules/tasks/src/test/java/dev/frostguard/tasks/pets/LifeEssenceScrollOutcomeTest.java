package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;

import org.junit.jupiter.api.Test;

class LifeEssenceScrollOutcomeTest {

    @Test
    void doesNotCountAnUnresolvedWeeklyScrollAsACompletedRun() {
        assertFalse(LifeEssenceRoutine.countsAsCompletedRun(true));
        assertTrue(LifeEssenceRoutine.countsAsCompletedRun(false));
    }

    @Test
    void storesTheNextMondayResetOnlyAsAConfirmedPurchaseTime() {
        ZonedDateTime tuesday = ZonedDateTime.of(2026, 9, 29, 15, 0, 0, 0, ZoneOffset.UTC);

        assertEquals(LocalDateTime.of(2026, 10, 5, 0, 0), LifeEssenceRoutine.nextMondayReset(tuesday));
    }

    @Test
    void recognizesMarketplaceWeeklyRefreshBanner() {
        assertTrue(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh("Refreshes In: 6d 00:05:56"));
        assertTrue(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh("refreshes in 1d 12:00:00"));
        assertFalse(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh("Marketplace"));
        assertFalse(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh(""));
        assertFalse(LifeEssenceRoutine.marketplaceShowsWeeklyRefresh(null));
    }
}
