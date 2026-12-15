package dev.frostguard.engine.calibration;

import dev.frostguard.engine.emulator.ScreencapMetrics;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Lightweight recognition-layer telemetry counters for before/after evaluation
 * of recognition latency, screenshot efficiency, OCR utilization, and stale
 * observation prevention.
 */
public final class RecognitionMetrics {

    private static final Logger logger = LoggerFactory.getLogger(RecognitionMetrics.class);
    private static final long SUMMARY_INTERVAL_EVENTS = 100L;

    private final ConcurrentHashMap<String, DeviceCounters> perDevice = new ConcurrentHashMap<>();
    private final LongAdder totalVerifications = new LongAdder();
    private final LongAdder totalStaleRejections = new LongAdder();
    private final LongAdder totalOcrCalls = new LongAdder();
    private final LongAdder totalOcrElapsedMs = new LongAdder();
    private final AtomicLong lastLoggedVerificationCount = new AtomicLong(0L);

    public void recordScreencap(String deviceKey, long elapsedMs) {
        counters(deviceKey).recordScreencap(elapsedMs);
    }

    public void recordVerification(String deviceKey, TransitionCategory category,
                                   long elapsedMs, int attempts, boolean verified,
                                   boolean calibrationActive) {
        counters(deviceKey).recordVerification(elapsedMs, attempts, verified);
        totalVerifications.increment();
        maybeLogSummary(deviceKey, category, calibrationActive);
    }

    public void recordStaleRejection(String deviceKey) {
        counters(deviceKey).staleRejections.increment();
        totalStaleRejections.increment();
    }

    public void recordOcr(String deviceKey, long elapsedMs, boolean succeeded) {
        counters(deviceKey).recordOcr(elapsedMs, succeeded);
        totalOcrCalls.increment();
        totalOcrElapsedMs.add(Math.max(0L, elapsedMs));
    }

    public Summary summaryFor(String deviceKey) {
        DeviceCounters c = perDevice.get(normalize(deviceKey));
        if (c == null) {
            return Summary.EMPTY;
        }
        return c.snapshot();
    }

    public long totalStaleRejections() {
        return totalStaleRejections.sum();
    }

    public long totalOcrCalls() {
        return totalOcrCalls.sum();
    }

    public long totalVerifications() {
        return totalVerifications.sum();
    }

    public void reset() {
        perDevice.clear();
        totalVerifications.reset();
        totalStaleRejections.reset();
        totalOcrCalls.reset();
        totalOcrElapsedMs.reset();
        lastLoggedVerificationCount.set(0L);
    }

    private DeviceCounters counters(String deviceKey) {
        return perDevice.computeIfAbsent(normalize(deviceKey), ignored -> new DeviceCounters());
    }

    private void maybeLogSummary(String deviceKey, TransitionCategory category, boolean calibrationActive) {
        if (!AdaptiveCalibrationSettings.telemetryEnabled()) {
            return;
        }
        long count = totalVerifications.sum();
        long prev = lastLoggedVerificationCount.get();
        if (count - prev >= SUMMARY_INTERVAL_EVENTS
                && lastLoggedVerificationCount.compareAndSet(prev, count)) {
            Summary s = summaryFor(deviceKey);
            logger.info("Recognition telemetry [device={} mode={} lastCategory={}]: "
                            + "verifications={} avgVerifyMs={} avgAttempts={} "
                            + "avgScreencapMs={} staleRejections={} ocrCalls={} avgOcrMs={} processScreencaps={}",
                    normalize(deviceKey),
                    calibrationActive ? "adaptive" : "baseline",
                    category,
                    s.verifications(),
                    s.avgVerifyMs(),
                    String.format(java.util.Locale.ROOT, "%.2f", s.avgAttempts()),
                    s.avgScreencapMs(),
                    s.staleRejections(),
                    s.ocrCalls(),
                    s.avgOcrMs(),
                    ScreencapMetrics.captureCount());
        }
    }

    private static String normalize(String deviceKey) {
        return deviceKey == null || deviceKey.isBlank() ? "default" : deviceKey.trim();
    }

    private static final class DeviceCounters {
        private final LongAdder screencaps = new LongAdder();
        private final LongAdder screencapElapsedMs = new LongAdder();
        private final LongAdder verifications = new LongAdder();
        private final LongAdder verifiedHits = new LongAdder();
        private final LongAdder verifyElapsedMs = new LongAdder();
        private final LongAdder verifyAttempts = new LongAdder();
        private final LongAdder staleRejections = new LongAdder();
        private final LongAdder ocrCalls = new LongAdder();
        private final LongAdder ocrSuccesses = new LongAdder();
        private final LongAdder ocrElapsedMs = new LongAdder();

        void recordScreencap(long elapsedMs) {
            screencaps.increment();
            screencapElapsedMs.add(Math.max(0L, elapsedMs));
        }

        void recordVerification(long elapsedMs, int attempts, boolean verified) {
            verifications.increment();
            if (verified) {
                verifiedHits.increment();
            }
            verifyElapsedMs.add(Math.max(0L, elapsedMs));
            verifyAttempts.add(Math.max(1, attempts));
        }

        void recordOcr(long elapsedMs, boolean succeeded) {
            ocrCalls.increment();
            if (succeeded) {
                ocrSuccesses.increment();
            }
            ocrElapsedMs.add(Math.max(0L, elapsedMs));
        }

        Summary snapshot() {
            long caps = screencaps.sum();
            long vers = verifications.sum();
            long ocrs = ocrCalls.sum();
            return new Summary(
                    caps,
                    caps == 0 ? 0L : screencapElapsedMs.sum() / caps,
                    vers,
                    verifiedHits.sum(),
                    vers == 0 ? 0L : verifyElapsedMs.sum() / vers,
                    vers == 0 ? 0.0 : (double) verifyAttempts.sum() / vers,
                    staleRejections.sum(),
                    ocrs,
                    ocrSuccesses.sum(),
                    ocrs == 0 ? 0L : ocrElapsedMs.sum() / ocrs);
        }
    }

    public record Summary(
            long screencaps,
            long avgScreencapMs,
            long verifications,
            long verifiedHits,
            long avgVerifyMs,
            double avgAttempts,
            long staleRejections,
            long ocrCalls,
            long ocrSuccesses,
            long avgOcrMs) {

        public static final Summary EMPTY = new Summary(0, 0, 0, 0, 0, 0.0, 0, 0, 0, 0);
    }
}
