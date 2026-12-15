package dev.frostguard.engine.calibration;

import java.util.Objects;

/**
 * Recognition and synchronization optimization coordinator.
 *
 * <p>Architectural boundary: this class optimizes screenshot cadence, visual
 * stability checks, stale-frame rejection, and OCR scheduling. It never
 * shortens or modifies task-level waits, game cooldowns, or task sequencing.
 */
public final class AdaptiveCalibrationEngine {

    private static volatile AdaptiveCalibrationEngine instance;

    private final DeviceCalibrationStore store;
    private final RecognitionMetrics metrics;

    public AdaptiveCalibrationEngine(DeviceCalibrationStore store, RecognitionMetrics metrics) {
        this.store = Objects.requireNonNull(store, "store");
        this.metrics = Objects.requireNonNull(metrics, "metrics");
    }

    public static AdaptiveCalibrationEngine obtain() {
        AdaptiveCalibrationEngine local = instance;
        if (local == null) {
            synchronized (AdaptiveCalibrationEngine.class) {
                local = instance;
                if (local == null) {
                    DeviceCalibrationStore defaultStore = new DeviceCalibrationStore();
                    local = new AdaptiveCalibrationEngine(defaultStore, new RecognitionMetrics());
                    Runtime.getRuntime().addShutdownHook(
                            new Thread(defaultStore::flushAll, "calibration-store-shutdown"));
                    instance = local;
                }
            }
        }
        return local;
    }

    public boolean isEnabled() {
        return AdaptiveCalibrationSettings.enabled();
    }

    public DeviceCalibrationStore store() {
        return store;
    }

    public RecognitionMetrics metrics() {
        return metrics;
    }

    public DeviceCalibrationProfile profileFor(String deviceKey) {
        return store.profileFor(deviceKey);
    }

    public void recordScreencapLatency(String deviceKey, long elapsedMs) {
        metrics.recordScreencap(deviceKey, elapsedMs);
        if (elapsedMs >= 0L) {
            store.profileFor(deviceKey).recordScreencapLatency(elapsedMs);
            store.flushIfDue(deviceKey);
        }
    }

    public void recordStaleObservation(String deviceKey) {
        metrics.recordStaleRejection(deviceKey);
        store.profileFor(deviceKey).recordStaleObservation();
        store.flushIfDue(deviceKey);
    }

    public void recordVerification(String deviceKey, TransitionCategory category,
                                   long elapsedMs, int attempts, boolean verified) {
        boolean active = isEnabled();
        metrics.recordVerification(deviceKey, category, elapsedMs, attempts, verified, active);
        if (verified && elapsedMs >= 0L) {
            store.profileFor(deviceKey).recordTransitionVerified(category, elapsedMs, attempts);
            store.flushIfDue(deviceKey);
        }
    }

    public void recordOcr(String deviceKey, long elapsedMs, boolean succeeded) {
        metrics.recordOcr(deviceKey, elapsedMs, succeeded);
    }

    /**
     * Computes the inter-attempt recognition poll delay.
     *
     * <p>When adaptive calibration is disabled, returns {@code configuredDelayMs}
     * unchanged. When enabled, subtracts the capture/match time already spent in
     * the previous attempt from {@code configuredDelayMs} so the caller's target
     * cadence and total wait budget are preserved without redundant sleep, while
     * keeping a safe minimum breathing room between ADB captures.
     */
    public long nextPollDelayMs(String deviceKey, TransitionCategory category,
                                long configuredDelayMs, long lastAttemptElapsedMs, int attemptNumber) {
        if (configuredDelayMs <= 0L) {
            return 0L;
        }
        if (!isEnabled()) {
            return configuredDelayMs;
        }
        DeviceCalibrationProfile profile = store.profileFor(deviceKey);
        long remaining = configuredDelayMs - Math.max(0L, lastAttemptElapsedMs);
        long backoffPad = profile.backoffLevel() > 0
                ? Math.round(configuredDelayMs * (0.15 * profile.backoffLevel()))
                : 0L;
        long floor = Math.min(configuredDelayMs,
                Math.max(DeviceCalibrationProfile.MIN_POLL_INTERVAL_MS, configuredDelayMs / 3L));
        return Math.max(floor, Math.min(configuredDelayMs, remaining + backoffPad));
    }

    public double stabilityThreshold(String deviceKey) {
        return store.profileFor(deviceKey).stabilityDeltaThreshold();
    }

    public boolean isFrameCurrentForOcr(String deviceKey, long frameEpoch) {
        if (!FrameEpochGuard.isFrameCurrent(deviceKey, frameEpoch)) {
            recordStaleObservation(deviceKey);
            return false;
        }
        return true;
    }
}
