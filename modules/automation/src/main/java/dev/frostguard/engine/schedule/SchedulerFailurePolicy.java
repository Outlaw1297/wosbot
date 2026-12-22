package dev.frostguard.engine.schedule;

import java.time.Duration;

/**
 * Decides how a queue continues after an unexpected error in its scheduler loop.
 *
 * <p>On 21 Dec 2026 such an error ended one queue's worker without a log line. Its sibling
 * kept waiting for that queue's turn, so the whole emulator stopped until a restart.
 */
final class SchedulerFailurePolicy {

    static final Duration MAX_RETRY_DELAY = Duration.ofMinutes(1);
    /** One bad tick is usually transient; a queue that keeps failing must not hold up its siblings. */
    static final int FAILURES_BEFORE_YIELD = 3;

    private SchedulerFailurePolicy() {
    }

    /** One second after the first failure, doubling up to {@link #MAX_RETRY_DELAY}. */
    static Duration retryDelay(int consecutiveFailures) {
        int doublings = Math.max(0, Math.min(consecutiveFailures - 1, 10));
        Duration delay = Duration.ofSeconds(1L << doublings);
        return delay.compareTo(MAX_RETRY_DELAY) > 0 ? MAX_RETRY_DELAY : delay;
    }

    static boolean mustYield(int consecutiveFailures) {
        return consecutiveFailures >= FAILURES_BEFORE_YIELD;
    }
}
