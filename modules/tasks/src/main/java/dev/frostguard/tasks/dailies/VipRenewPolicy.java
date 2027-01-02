package dev.frostguard.tasks.dailies;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Monthly VIP renews from the on-screen remaining timer. A stored next-buy time
 * copied across profiles is ignored once the VIP page can be read.
 */
final class VipRenewPolicy {

    static final Duration RENEW_LEAD = Duration.ofDays(1);
    static final Duration SUCCESS_GAIN = Duration.ofDays(20);

    private VipRenewPolicy() {
    }

    static boolean shouldRenew(Duration remaining, boolean activateVisible) {
        if (activateVisible) {
            return true;
        }
        return remaining != null && remaining.compareTo(RENEW_LEAD) <= 0;
    }

    static boolean purchaseConfirmed(Duration before, Duration after) {
        if (after == null) {
            return false;
        }
        if (before == null) {
            return after.compareTo(SUCCESS_GAIN) >= 0;
        }
        return after.compareTo(before.plus(SUCCESS_GAIN)) >= 0;
    }

    static LocalDateTime nextCheck(LocalDateTime now, Duration remaining) {
        if (remaining == null || remaining.isNegative() || remaining.isZero()) {
            return now.plusMinutes(15);
        }
        if (remaining.compareTo(RENEW_LEAD) <= 0) {
            return now.plusMinutes(15);
        }
        return now.plus(remaining.minus(RENEW_LEAD));
    }
}
