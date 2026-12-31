package dev.frostguard.engine.calibration;

import dev.frostguard.engine.helper.SettledFrameScope;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Tracks a monotonically increasing per-device input epoch so cached or pinned
 * frames captured before an input action (tap, swipe, back, text) can never be
 * mistaken for post-action screen state.
 */
public final class FrameEpochGuard {

    private static final ConcurrentHashMap<String, AtomicLong> INPUT_EPOCHS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AtomicLong> LAST_CAPTURE_EPOCHS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> LAST_INPUT_NANOS = new ConcurrentHashMap<>();

    private FrameEpochGuard() {
    }

    /** Advances the device's action epoch and invalidates any thread-local settled frame. */
    public static long onInputDispatched(String deviceIndex) {
        String key = normalize(deviceIndex);
        long nextEpoch = INPUT_EPOCHS.computeIfAbsent(key, ignored -> new AtomicLong(0L)).incrementAndGet();
        LAST_INPUT_NANOS.put(key, System.nanoTime());
        SettledFrameScope.invalidateCurrent();
        return nextEpoch;
    }

    /** Returns true when no input was dispatched to the device within the last {@code quietMillis}. */
    public static boolean isInputSettled(String deviceIndex, long quietMillis) {
        Long last = LAST_INPUT_NANOS.get(normalize(deviceIndex));
        return last == null || System.nanoTime() - last >= quietMillis * 1_000_000L;
    }

    /** Returns the device's current action epoch (0 before any input). */
    public static long currentEpoch(String deviceIndex) {
        AtomicLong epoch = INPUT_EPOCHS.get(normalize(deviceIndex));
        return epoch == null ? 0L : epoch.get();
    }

    /** Records the action epoch observed when a fresh screencap began. */
    public static void recordCapture(String deviceIndex, long capturedAtEpoch) {
        String key = normalize(deviceIndex);
        LAST_CAPTURE_EPOCHS.computeIfAbsent(key, ignored -> new AtomicLong(-1L)).set(capturedAtEpoch);
    }

    /** Returns true when {@code frameEpoch} is at least as new as the device's current input epoch. */
    public static boolean isFrameCurrent(String deviceIndex, long frameEpoch) {
        return frameEpoch >= currentEpoch(deviceIndex);
    }

    /** Returns true when the last screencap for {@code deviceIndex} was taken at or after the latest input. */
    public static boolean isLastCaptureCurrent(String deviceIndex) {
        AtomicLong last = LAST_CAPTURE_EPOCHS.get(normalize(deviceIndex));
        return last != null && last.get() >= currentEpoch(deviceIndex);
    }

    public static void reset(String deviceIndex) {
        String key = normalize(deviceIndex);
        INPUT_EPOCHS.remove(key);
        LAST_CAPTURE_EPOCHS.remove(key);
        LAST_INPUT_NANOS.remove(key);
    }

    public static void resetAll() {
        INPUT_EPOCHS.clear();
        LAST_CAPTURE_EPOCHS.clear();
        LAST_INPUT_NANOS.clear();
    }

    private static String normalize(String deviceIndex) {
        return deviceIndex == null || deviceIndex.isBlank() ? "default" : deviceIndex.trim();
    }
}
