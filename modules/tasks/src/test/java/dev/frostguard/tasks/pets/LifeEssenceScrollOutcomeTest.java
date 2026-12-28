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
    void scrollCooldownEndsAtTheUtcMondayReset() {
        LocalDateTime stored = LocalDateTime.of(2026, 12, 28, 0, 0);
        ZoneOffset pacific = ZoneOffset.ofHours(-7);

        assertFalse(LifeEssenceRoutine.scrollCooldownExpired(stored,
                ZonedDateTime.of(2026, 12, 27, 16, 59, 0, 0, pacific)));
        assertTrue(LifeEssenceRoutine.scrollCooldownExpired(stored,
                ZonedDateTime.of(2026, 12, 27, 17, 1, 0, 0, pacific)));
    }

    @Test
    void acceptsOnlyARefreshBannerThatCountsDownToTheMondayReset() {
        ZonedDateTime sunday = ZonedDateTime.of(2026, 12, 27, 21, 0, 0, 0, ZoneOffset.UTC);
        ZonedDateTime saturday = sunday.minusDays(1);

        assertTrue(banner("Refreshes In: 03:00:00", "03:00:00").countsToWeeklyReset(sunday));
        assertTrue(banner("Refreshes In: Id 03:00:00", "Id03:00:00").countsToWeeklyReset(saturday));
        assertTrue(banner("Refreshes In: Id 03:00:00", "1Id03:00:00").countsToWeeklyReset(saturday));
        assertFalse(banner("Refreshes In: 03:00:00", "03:00:00").countsToWeeklyReset(saturday));
        assertFalse(banner("Refreshes In: 03:00:00", "3:00").countsToWeeklyReset(sunday));
        assertFalse(banner("Marketplace", "03:00:00").countsToWeeklyReset(sunday));
        assertFalse(banner(null, null).countsToWeeklyReset(sunday));
    }

    private static LifeEssenceMarketplace.RefreshBanner banner(String label, String countdown) {
        return new LifeEssenceMarketplace.RefreshBanner(label, countdown);
    }
}
