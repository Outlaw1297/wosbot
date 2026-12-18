package dev.frostguard.engine.emulator;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Stops restarting an emulator that does not come back. After
 * {@link #FAILURES_BEFORE_PAUSE} restarts in a row end without ADB, recovery is
 * paused for {@link #PAUSE}; one failure after a pause pauses it again. Any
 * successful ADB action clears the count.
 */
final class EmulatorRecoveryBackoff {

    static final int FAILURES_BEFORE_PAUSE = 3;
    static final Duration PAUSE = Duration.ofMinutes(15);

    private final Clock clock;
    private final ConcurrentHashMap<String, Integer> failures = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, Instant> pausedUntil = new ConcurrentHashMap<>();

    EmulatorRecoveryBackoff(Clock clock) {
        this.clock = clock;
    }

    Optional<Instant> pausedUntil(String idx) {
        Instant until = pausedUntil.get(idx);
        return until != null && clock.instant().isBefore(until) ? Optional.of(until) : Optional.empty();
    }

    /** Records a restart that did not bring ADB back; returns the pause end when this starts a pause. */
    Optional<Instant> failed(String idx) {
        int count = failures.merge(idx, 1, Integer::sum);
        if (count < FAILURES_BEFORE_PAUSE) {
            return Optional.empty();
        }
        Instant until = clock.instant().plus(PAUSE);
        pausedUntil.put(idx, until);
        failures.put(idx, FAILURES_BEFORE_PAUSE - 1);
        return Optional.of(until);
    }

    void succeeded(String idx) {
        failures.remove(idx);
        pausedUntil.remove(idx);
    }

    int failureCount(String idx) {
        return failures.getOrDefault(idx, 0);
    }
}
