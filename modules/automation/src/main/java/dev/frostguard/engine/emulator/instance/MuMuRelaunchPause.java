package dev.frostguard.engine.emulator.instance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;

/**
 * Leaves a MuMu instance closed for a moment before it is launched again.
 *
 * <p>From 22 to 26 Dec 2026, 26% of 86 launches within five seconds of the instance's own
 * shutdown ended in a frozen renderer, against 13% of 662 later ones. Whether the pause
 * itself lowers that rate is not proven yet. Gaps beyond ten seconds showed no further gain.
 */
final class MuMuRelaunchPause {

    private static final Logger log = LoggerFactory.getLogger(MuMuRelaunchPause.class);

    static final Duration MINIMUM_GAP = Duration.ofSeconds(10);

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    private final LongSupplier nowMs;
    private final Sleeper sleeper;
    private final ConcurrentHashMap<String, Long> closedAtMs = new ConcurrentHashMap<>();

    MuMuRelaunchPause(LongSupplier nowMs, Sleeper sleeper) {
        this.nowMs = nowMs;
        this.sleeper = sleeper;
    }

    static MuMuRelaunchPause realTime() {
        return new MuMuRelaunchPause(() -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()), Thread::sleep);
    }

    void closed(String identifier) {
        closedAtMs.put(identifier, nowMs.getAsLong());
    }

    /** Waits out the rest of the gap; false when interrupted, so the caller must not launch. */
    boolean awaitBeforeLaunch(String identifier) {
        Long closedAt = closedAtMs.get(identifier);
        long remaining = closedAt == null ? 0 : MINIMUM_GAP.toMillis() - (nowMs.getAsLong() - closedAt);
        if (remaining <= 0) {
            return true;
        }
        log.info("Waiting {} ms before launching MuMu instance {} so it stays closed for {} seconds",
                remaining, identifier, MINIMUM_GAP.toSeconds());
        try {
            sleeper.sleep(remaining);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("Launch of MuMu instance {} interrupted while waiting", identifier);
            return false;
        }
    }
}
