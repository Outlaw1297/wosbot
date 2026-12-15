package dev.frostguard.engine.calibration;

import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import dev.frostguard.vision.ocr.TesseractOcrProvider;

import java.util.Objects;

/**
 * Coordinates OCR retries and telemetry with {@link AdaptiveCalibrationEngine}
 * so OCR engines are scheduled on current-epoch frames and inter-attempt retry
 * delays adapt to device latency when calibration is enabled.
 */
public final class AdaptiveOcrScheduler {

    private final AdaptiveCalibrationEngine engine;

    public AdaptiveOcrScheduler(AdaptiveCalibrationEngine engine) {
        this.engine = Objects.requireNonNull(engine, "engine");
    }

    public static AdaptiveOcrScheduler obtain() {
        return new AdaptiveOcrScheduler(AdaptiveCalibrationEngine.obtain());
    }

    /**
     * Builds a {@link ResilientOcrExecutor} wired to the device's adaptive
     * retry cadence and recognition telemetry.
     */
    public <R> ResilientOcrExecutor<R> executorFor(String deviceKey,
                                                   ResilientOcrExecutor.TextExtractor extractor) {
        return new ResilientOcrExecutor<>(
                extractor,
                (configuredPauseMs, lastAttemptElapsedMs, attemptNumber) -> engine.nextPollDelayMs(
                        deviceKey,
                        TransitionCategory.TEMPLATE_POLL,
                        configuredPauseMs,
                        lastAttemptElapsedMs,
                        attemptNumber),
                (elapsedMs, accepted) -> engine.recordOcr(deviceKey, elapsedMs, accepted));
    }

    public boolean allowOcrOnFrame(String deviceKey, long frameEpoch) {
        return engine.isFrameCurrentForOcr(deviceKey, frameEpoch);
    }

    public TesseractOcrProvider.PoolStats poolStats() {
        return TesseractOcrProvider.poolStats();
    }
}
