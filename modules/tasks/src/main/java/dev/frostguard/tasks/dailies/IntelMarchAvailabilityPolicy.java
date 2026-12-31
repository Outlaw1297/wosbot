package dev.frostguard.tasks.dailies;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import dev.frostguard.api.domain.MarchCountdownKind;
import dev.frostguard.api.domain.MarchSlotAvailability;
import dev.frostguard.api.domain.MarchSlotState;

final class IntelMarchAvailabilityPolicy {

    static final Duration UNKNOWN_RELEASE_RETRY = Duration.ofMinutes(5);
    /** Re-check a full queue at least hourly, in case a march is recalled early. */
    static final Duration MAX_FULL_QUEUE_WAIT = Duration.ofHours(1);
    private static final Duration MIN_FULL_QUEUE_WAIT = Duration.ofMinutes(1);
    /** Longest wait for one of this visit's own beast marches before Intel leaves instead. */
    static final Duration MAX_IN_VISIT_WAIT = Duration.ofSeconds(90);
    static final int MAX_IN_VISIT_WAITS = 3;
    /** Covers the battle and the march slot freeing after the travel x2 estimate. */
    static final Duration OWN_BEAST_RETURN_GRACE = Duration.ofSeconds(5);

    private IntelMarchAvailabilityPolicy() {
    }

    static Decision assess(List<MarchSlotState> slots) {
        if (slots == null || slots.isEmpty()) {
            return new Decision(false, UNKNOWN_RELEASE_RETRY, false, 0);
        }

        int idleCount = (int) slots.stream().filter(MarchSlotState::isIdle).count();
        if (idleCount > 0) {
            return new Decision(true, Duration.ZERO, false, idleCount);
        }

        Duration exactRelease = slots.stream()
                .filter(MarchSlotState::hasExactReleaseCountdown)
                .map(MarchSlotState::countdown)
                .min(Duration::compareTo)
                .orElse(null);
        if (exactRelease != null) {
            return new Decision(false, exactRelease, true, 0);
        }
        return new Decision(false, UNKNOWN_RELEASE_RETRY, false, 0);
    }

    /**
     * Wait after the march panel showed a full queue. A gathering march frees its slot
     * no sooner than its work countdown ends, and a returning march exactly when its
     * countdown ends, so when every occupied slot has one of those the earliest is a
     * safe retry. A slot without such a countdown could free at any time.
     */
    static Duration fullQueueRetry(List<MarchSlotState> slots) {
        Duration earliest = earliestBoundedRelease(slots);
        if (earliest == null) {
            return UNKNOWN_RELEASE_RETRY;
        }
        if (earliest.compareTo(MIN_FULL_QUEUE_WAIT) < 0) {
            return MIN_FULL_QUEUE_WAIT;
        }
        return earliest.compareTo(MAX_FULL_QUEUE_WAIT) > 0 ? MAX_FULL_QUEUE_WAIT : earliest;
    }

    static String describeFullQueueRetry(List<MarchSlotState> slots) {
        if (slots == null || slots.isEmpty()) {
            return "march queue unreadable";
        }
        Duration earliest = earliestBoundedRelease(slots);
        if (earliest == null) {
            return "a slot has no return or gather countdown";
        }
        return "earliest return or gather end in " + earliest.toMinutes() + " min, capped at "
                + MAX_FULL_QUEUE_WAIT.toMinutes() + " min";
    }

    private static Duration earliestBoundedRelease(List<MarchSlotState> slots) {
        if (slots == null || slots.isEmpty()) {
            return null;
        }
        Duration earliest = null;
        boolean anyOccupied = false;
        for (MarchSlotState slot : slots) {
            if (slot.availability() == MarchSlotAvailability.LOCKED) {
                continue;
            }
            if (slot.availability() != MarchSlotAvailability.OCCUPIED) {
                return null;
            }
            anyOccupied = true;
            Duration bound = releaseBound(slot);
            if (bound == null) {
                return null;
            }
            earliest = earliest == null || bound.compareTo(earliest) < 0 ? bound : earliest;
        }
        return anyOccupied ? earliest : null;
    }

    private static Duration releaseBound(MarchSlotState slot) {
        if (slot.hasExactReleaseCountdown()) {
            return slot.countdown();
        }
        if (slot.countdown() != null && slot.countdownKind() == MarchCountdownKind.WORK_REMAINING) {
            return slot.countdown();
        }
        return null;
    }

    static LocalDateTime resolveNextRelease(
            LocalDateTime now,
            LocalDateTime queueRelease,
            List<LocalDateTime> knownBeastReturns) {
        LocalDateTime validQueueRelease = futureOrNull(now, queueRelease);
        LocalDateTime validBeastReturn = knownBeastReturns == null ? null : knownBeastReturns.stream()
                .filter(candidate -> futureOrNull(now, candidate) != null)
                .min(LocalDateTime::compareTo)
                .orElse(null);

        if (validQueueRelease == null) {
            return validBeastReturn == null ? now.plus(UNKNOWN_RELEASE_RETRY) : validBeastReturn;
        }
        if (validBeastReturn == null) {
            return validQueueRelease;
        }
        return validQueueRelease.isBefore(validBeastReturn) ? validQueueRelease : validBeastReturn;
    }

    /**
     * A beast march sent by this visit frees its slot at a known time, so a full
     * queue is held until then. Returns null when no such march is still out.
     */
    static LocalDateTime ownBeastRelease(LocalDateTime now, List<LocalDateTime> knownBeastReturns) {
        if (knownBeastReturns == null) {
            return null;
        }
        return knownBeastReturns.stream()
                .filter(candidate -> futureOrNull(now, candidate) != null)
                .min(LocalDateTime::compareTo)
                .map(release -> release.plus(OWN_BEAST_RETURN_GRACE))
                .orElse(null);
    }

    /**
     * Whether to wait inside this visit for an own beast march. Leaving re-enables
     * auto-join, and a shared bot may not return to this profile for a long time.
     */
    static boolean waitsInVisit(LocalDateTime now, LocalDateTime release, boolean ownBeast, int waitsSoFar) {
        if (!ownBeast || release == null || waitsSoFar >= MAX_IN_VISIT_WAITS) {
            return false;
        }
        return Duration.between(now, release).compareTo(MAX_IN_VISIT_WAIT) <= 0;
    }

    /**
     * A Deploy miss with a free slot is usually a queue that was full at Attack and
     * freed while Deploy was polled. Returns when to try again after an own beast
     * march that was still out at Attack, or null when there is no such short wait.
     */
    static LocalDateTime deployMissRelease(
            LocalDateTime attackedAt, LocalDateTime now, List<LocalDateTime> knownBeastReturns, int waitsSoFar) {
        LocalDateTime release = ownBeastRelease(attackedAt, knownBeastReturns);
        if (release == null) {
            return null;
        }
        LocalDateTime earliest = now.plus(OWN_BEAST_RETURN_GRACE);
        if (release.isBefore(earliest)) {
            release = earliest;
        }
        return waitsInVisit(now, release, true, waitsSoFar) ? release : null;
    }

    /** Next run when only held beasts remain; never sooner than a minute from now. */
    static LocalDateTime heldBeastRetry(LocalDateTime now, LocalDateTime release) {
        LocalDateTime earliest = now.plus(MIN_FULL_QUEUE_WAIT);
        return release == null || release.isBefore(earliest) ? earliest : release;
    }

    private static LocalDateTime futureOrNull(LocalDateTime now, LocalDateTime candidate) {
        return candidate != null && candidate.isAfter(now) ? candidate : null;
    }

    record Decision(boolean available, Duration retryDelay, boolean exactRelease, int idleCount) {
    }
}
