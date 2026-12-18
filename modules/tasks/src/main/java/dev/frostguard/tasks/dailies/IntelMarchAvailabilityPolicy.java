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

    private static LocalDateTime futureOrNull(LocalDateTime now, LocalDateTime candidate) {
        return candidate != null && candidate.isAfter(now) ? candidate : null;
    }

    record Decision(boolean available, Duration retryDelay, boolean exactRelease, int idleCount) {
    }
}
