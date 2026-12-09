package dev.frostguard.engine.emulator;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Process-wide screencap counters for before/after timing of vision-heavy visits.
 *
 * <p>Usage around a busy routine:
 * <pre>{@code
 * long before = ScreencapMetrics.getAndResetCaptureCount();
 * // ... run Initialize / Intel / city nav ...
 * long caps = ScreencapMetrics.getAndResetCaptureCount();
 * }</pre>
 */
public final class ScreencapMetrics {

    private static final AtomicLong CAPTURES = new AtomicLong();

    private ScreencapMetrics() {
    }

    public static void recordCapture() {
        CAPTURES.incrementAndGet();
    }

    public static long captureCount() {
        return CAPTURES.get();
    }

    /** Returns the count since the previous reset, then zeroes the counter. */
    public static long getAndResetCaptureCount() {
        return CAPTURES.getAndSet(0L);
    }
}
