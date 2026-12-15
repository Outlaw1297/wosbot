package dev.frostguard.engine.helper;

import java.util.Objects;
import java.util.function.Supplier;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.calibration.AdaptiveCalibrationEngine;
import dev.frostguard.engine.calibration.FrameEpochGuard;
import dev.frostguard.engine.emulator.EmulatorController;

/**
 * Thread-local pin of one {@link RawImageData} for multi-template / multi-OCR
 * checks on a settled screen. Capture once; invalidate after taps or settle sleeps.
 *
 * <p>When no scope is open, {@link #currentOrCapture} always takes a fresh
 * screencap so call sites remain safe without an explicit scope.
 */
public final class SettledFrameScope implements AutoCloseable {

    private static final ThreadLocal<SettledFrameScope> CURRENT = new ThreadLocal<>();

    private final String deviceIndex;
    private RawImageData frame;
    private long frameEpoch = -1L;
    private final SettledFrameScope previous;

    private SettledFrameScope(String deviceIndex, SettledFrameScope previous) {
        this.deviceIndex = Objects.requireNonNull(deviceIndex, "deviceIndex");
        this.previous = previous;
    }

    /** Opens a scope for {@code deviceIndex} on the calling worker thread. */
    public static SettledFrameScope open(EmulatorController ignored, String deviceIndex) {
        SettledFrameScope previous = CURRENT.get();
        SettledFrameScope scope = new SettledFrameScope(deviceIndex, previous);
        CURRENT.set(scope);
        return scope;
    }

    /** Opens a scope without an emulator handle (tests / nested helpers). */
    public static SettledFrameScope open(String deviceIndex) {
        return open(null, deviceIndex);
    }

    /**
     * Returns the pinned frame when a matching scope is open; otherwise captures.
     * Also pins the result into the current scope for subsequent reuse.
     */
    public static RawImageData currentOrCapture(EmulatorController emu, String deviceIndex) {
        Objects.requireNonNull(emu, "emu");
        return currentOrCapture(deviceIndex, () -> emu.captureScreen(deviceIndex));
    }

    /** Capture hook for unit tests that supply a counting stub. */
    public static RawImageData currentOrCapture(String deviceIndex, Supplier<RawImageData> capture) {
        Objects.requireNonNull(deviceIndex, "deviceIndex");
        Objects.requireNonNull(capture, "capture");
        SettledFrameScope scope = CURRENT.get();
        if (scope != null && deviceIndex.equals(scope.deviceIndex) && scope.frame != null) {
            if (FrameEpochGuard.isFrameCurrent(deviceIndex, scope.frameEpoch)) {
                return scope.frame;
            }
            scope.frame = null;
            scope.frameEpoch = -1L;
            AdaptiveCalibrationEngine.obtain().recordStaleObservation(deviceIndex);
        }
        long captureEpoch = FrameEpochGuard.currentEpoch(deviceIndex);
        RawImageData captured = Objects.requireNonNull(capture.get(), "capture returned null");
        FrameEpochGuard.recordCapture(deviceIndex, captureEpoch);
        if (scope != null && deviceIndex.equals(scope.deviceIndex)) {
            scope.frame = captured;
            scope.frameEpoch = captureEpoch;
        }
        return captured;
    }

    /** Drops the pinned frame so the next read pays for a fresh screencap. */
    public static void invalidateCurrent() {
        SettledFrameScope scope = CURRENT.get();
        if (scope != null) {
            scope.frame = null;
            scope.frameEpoch = -1L;
        }
    }

    @Override
    public void close() {
        if (CURRENT.get() == this) {
            CURRENT.set(previous);
        }
    }
}
