package dev.frostguard.engine.calibration;

import java.util.EnumMap;
import java.util.Map;

/**
 * Learned recognition timing parameters for one emulator device.
 * All values are clamped to safe recognition bounds and updated with an
 * exponentially weighted moving average (EWMA).
 */
public final class DeviceCalibrationProfile {

    public static final double EWMA_ALPHA = 0.25;
    public static final long MIN_SCREENCAP_MS = 40L;
    public static final long MAX_SCREENCAP_MS = 3_000L;
    public static final long MIN_POLL_INTERVAL_MS = 60L;
    public static final long MAX_POLL_INTERVAL_MS = 1_500L;
    public static final long MIN_INITIAL_POLL_DELAY_MS = 50L;
    public static final long MAX_INITIAL_POLL_DELAY_MS = 1_500L;
    public static final double MIN_STABILITY_DELTA = 1.5;
    public static final double MAX_STABILITY_DELTA = 18.0;
    public static final double DEFAULT_STABILITY_DELTA = 4.5;

    private final String deviceKey;
    private double screencapLatencyMs = 220.0;
    private double initialPollDelayMs = 150.0;
    private double pollIntervalMs = 200.0;
    private double stabilityDeltaThreshold = DEFAULT_STABILITY_DELTA;
    private final EnumMap<TransitionCategory, Double> transitionSettleMs =
            new EnumMap<>(TransitionCategory.class);
    private long staleObservationCount;
    private long totalObservations;
    private int backoffLevel;

    public DeviceCalibrationProfile(String deviceKey) {
        this.deviceKey = deviceKey == null || deviceKey.isBlank() ? "default" : deviceKey.trim();
        for (TransitionCategory category : TransitionCategory.values()) {
            transitionSettleMs.put(category, (double) category.defaultSettleMs());
        }
    }

    public String deviceKey() {
        return deviceKey;
    }

    public synchronized long screencapLatencyMs() {
        return clamp(Math.round(screencapLatencyMs), MIN_SCREENCAP_MS, MAX_SCREENCAP_MS);
    }

    public synchronized long initialPollDelayMs() {
        double scaled = initialPollDelayMs * backoffMultiplier();
        return clamp(Math.round(scaled), MIN_INITIAL_POLL_DELAY_MS, MAX_INITIAL_POLL_DELAY_MS);
    }

    public synchronized long pollIntervalMs() {
        double scaled = pollIntervalMs * backoffMultiplier();
        return clamp(Math.round(scaled), MIN_POLL_INTERVAL_MS, MAX_POLL_INTERVAL_MS);
    }

    public synchronized double stabilityDeltaThreshold() {
        return clampDouble(stabilityDeltaThreshold, MIN_STABILITY_DELTA, MAX_STABILITY_DELTA);
    }

    public synchronized long transitionSettleMs(TransitionCategory category) {
        TransitionCategory key = category == null ? TransitionCategory.TEMPLATE_POLL : category;
        double base = transitionSettleMs.getOrDefault(key, (double) key.defaultSettleMs());
        return key.clampSettleMs(Math.round(base * backoffMultiplier()));
    }

    public synchronized long staleObservationCount() {
        return staleObservationCount;
    }

    public synchronized long totalObservations() {
        return totalObservations;
    }

    public synchronized int backoffLevel() {
        return backoffLevel;
    }

    public synchronized void recordScreencapLatency(long elapsedMs) {
        if (elapsedMs < 0) {
            return;
        }
        long clamped = clamp(elapsedMs, MIN_SCREENCAP_MS, MAX_SCREENCAP_MS);
        screencapLatencyMs = ewma(screencapLatencyMs, clamped);
        totalObservations++;
    }

    public synchronized void recordTransitionVerified(TransitionCategory category, long elapsedMs, int attempts) {
        if (elapsedMs < 0) {
            return;
        }
        TransitionCategory key = category == null ? TransitionCategory.TEMPLATE_POLL : category;
        long clampedSettle = key.clampSettleMs(elapsedMs);
        double current = transitionSettleMs.getOrDefault(key, (double) key.defaultSettleMs());
        transitionSettleMs.put(key, ewma(current, clampedSettle));

        if (attempts <= 1) {
            pollIntervalMs = clampDouble(ewma(pollIntervalMs, Math.max(MIN_POLL_INTERVAL_MS, screencapLatencyMs * 0.6)),
                    MIN_POLL_INTERVAL_MS, MAX_POLL_INTERVAL_MS);
            if (backoffLevel > 0) {
                backoffLevel--;
            }
        } else {
            double perAttempt = Math.max(MIN_POLL_INTERVAL_MS, (double) elapsedMs / attempts);
            pollIntervalMs = clampDouble(ewma(pollIntervalMs, perAttempt),
                    MIN_POLL_INTERVAL_MS, MAX_POLL_INTERVAL_MS);
        }
        initialPollDelayMs = clampDouble(
                ewma(initialPollDelayMs, Math.min(clampedSettle * 0.5, MAX_INITIAL_POLL_DELAY_MS)),
                MIN_INITIAL_POLL_DELAY_MS, MAX_INITIAL_POLL_DELAY_MS);
        totalObservations++;
    }

    /**
     * Increases conservative recognition backoff when a stale observation is detected,
     * preventing over-aggressive polling from reading mid-transition frames.
     */
    public synchronized void recordStaleObservation() {
        staleObservationCount++;
        backoffLevel = Math.min(4, backoffLevel + 1);
    }

    public synchronized Snapshot snapshot() {
        EnumMap<TransitionCategory, Long> transitions = new EnumMap<>(TransitionCategory.class);
        for (TransitionCategory category : TransitionCategory.values()) {
            transitions.put(category, Math.round(transitionSettleMs.getOrDefault(
                    category, (double) category.defaultSettleMs())));
        }
        return new Snapshot(
                deviceKey,
                Math.round(screencapLatencyMs),
                Math.round(initialPollDelayMs),
                Math.round(pollIntervalMs),
                stabilityDeltaThreshold(),
                transitions,
                staleObservationCount,
                totalObservations,
                backoffLevel);
    }

    public synchronized void restore(Snapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        this.screencapLatencyMs = clamp(snapshot.screencapLatencyMs(), MIN_SCREENCAP_MS, MAX_SCREENCAP_MS);
        this.initialPollDelayMs = clamp(snapshot.initialPollDelayMs(), MIN_INITIAL_POLL_DELAY_MS, MAX_INITIAL_POLL_DELAY_MS);
        this.pollIntervalMs = clamp(snapshot.pollIntervalMs(), MIN_POLL_INTERVAL_MS, MAX_POLL_INTERVAL_MS);
        this.stabilityDeltaThreshold = clampDouble(snapshot.stabilityDeltaThreshold(),
                MIN_STABILITY_DELTA, MAX_STABILITY_DELTA);
        if (snapshot.transitionSettleMs() != null) {
            for (Map.Entry<TransitionCategory, Long> entry : snapshot.transitionSettleMs().entrySet()) {
                if (entry.getKey() != null && entry.getValue() != null) {
                    this.transitionSettleMs.put(entry.getKey(),
                            (double) entry.getKey().clampSettleMs(entry.getValue()));
                }
            }
        }
        this.staleObservationCount = Math.max(0L, snapshot.staleObservationCount());
        this.totalObservations = Math.max(0L, snapshot.totalObservations());
        this.backoffLevel = Math.max(0, Math.min(4, snapshot.backoffLevel()));
    }

    private double backoffMultiplier() {
        return 1.0 + (backoffLevel * 0.20);
    }

    private static double ewma(double current, double sample) {
        return (1.0 - EWMA_ALPHA) * current + EWMA_ALPHA * sample;
    }

    private static long clamp(long value, long min, long max) {
        return Math.max(min, Math.min(max, value));
    }

    private static double clampDouble(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    public record Snapshot(
            String deviceKey,
            long screencapLatencyMs,
            long initialPollDelayMs,
            long pollIntervalMs,
            double stabilityDeltaThreshold,
            Map<TransitionCategory, Long> transitionSettleMs,
            long staleObservationCount,
            long totalObservations,
            int backoffLevel) {
    }
}
