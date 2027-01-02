package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class VipRenewPolicyTest {

    @Test
    void renewsWhenExpiredOrInsideTheLastDay() {
        assertTrue(VipRenewPolicy.shouldRenew(Duration.ZERO, false));
        assertTrue(VipRenewPolicy.shouldRenew(Duration.ofHours(12), false));
        assertTrue(VipRenewPolicy.shouldRenew(Duration.ofDays(114), true));
        assertFalse(VipRenewPolicy.shouldRenew(Duration.ofDays(114), false));
        assertFalse(VipRenewPolicy.shouldRenew(null, false));
    }

    @Test
    void purchaseRequiresAThirtyDayGain() {
        assertTrue(VipRenewPolicy.purchaseConfirmed(Duration.ofHours(6), Duration.ofDays(30)));
        assertFalse(VipRenewPolicy.purchaseConfirmed(Duration.ofDays(114), Duration.ofDays(114)));
        assertFalse(VipRenewPolicy.purchaseConfirmed(Duration.ofDays(10), null));
    }

    @Test
    void nextCheckFollowsTheScreenTimerInsteadOfACopiedCooldown() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 1, 20, 0);
        assertEquals(now.plusDays(113), VipRenewPolicy.nextCheck(now, Duration.ofDays(114)));
        assertEquals(now.plusMinutes(15), VipRenewPolicy.nextCheck(now, Duration.ofHours(3)));
    }
}
