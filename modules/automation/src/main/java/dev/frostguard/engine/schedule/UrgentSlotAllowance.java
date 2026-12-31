package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.Instant;

/**
 * Limits how often one profile may pass the slot queue for the same need. A failed shield
 * retries every 10 to 15 minutes and a failed start every 5, so without a limit a few
 * failing profiles would keep taking every free slot.
 */
final class UrgentSlotAllowance {

    static final int LIMIT = 2;
    /** Gives a shield that kept failing another chance within a day-long event. */
    static final Duration SHIELD_RECOVERY = Duration.ofHours(4);
    /** More than the jitter of reading the same shield timer twice. */
    private static final Duration SHIELD_EXTENSION = Duration.ofMinutes(10);

    private Instant trapEnd;
    private int trapGrants;

    private Instant shieldSince;
    private Instant shieldCoveredUntil;
    private int shieldGrants;

    synchronized boolean trapAvailable(Instant end) {
        if (!end.equals(trapEnd)) {
            trapEnd = end;
            trapGrants = 0;
        }
        return trapGrants < LIMIT;
    }

    /** Returns true when this grant used up the allowance. */
    synchronized boolean useTrap(Instant end) {
        trapAvailable(end);
        return ++trapGrants == LIMIT;
    }

    /**
     * @param expiresAt confirmed end of the current shield, or null when none is known
     */
    synchronized boolean shieldAvailable(Instant now, Instant expiresAt) {
        if (shieldSince != null && (renewed(expiresAt) || !now.isBefore(shieldSince.plus(SHIELD_RECOVERY)))) {
            shieldSince = null;
            shieldCoveredUntil = null;
            shieldGrants = 0;
        }
        return shieldGrants < LIMIT;
    }

    /** Returns true when this grant used up the allowance. */
    synchronized boolean useShield(Instant now, Instant expiresAt, Duration lead) {
        shieldAvailable(now, expiresAt);
        if (shieldSince == null) {
            shieldSince = now;
        }
        // A shield first read during the visit may be the old one that is about to expire.
        // Only cover reaching past the reapply lead proves that the need was met.
        Instant covered = now.plus(lead);
        if (expiresAt != null && expiresAt.isAfter(covered)) {
            covered = expiresAt;
        }
        shieldCoveredUntil = covered;
        return ++shieldGrants == LIMIT;
    }

    private boolean renewed(Instant expiresAt) {
        return expiresAt != null && shieldCoveredUntil != null
                && expiresAt.isAfter(shieldCoveredUntil.plus(SHIELD_EXTENSION));
    }
}
