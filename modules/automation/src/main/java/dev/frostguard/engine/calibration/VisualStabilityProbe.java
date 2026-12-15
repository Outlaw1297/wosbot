package dev.frostguard.engine.calibration;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;

import java.util.Objects;
import java.util.function.Supplier;

/**
 * Lightweight downsampled ROI frame-difference probe used to detect when an
 * in-game UI transition or fade has visually settled before running heavier
 * template matching or OCR.
 */
public final class VisualStabilityProbe {

    private static final int DEFAULT_STRIDE_PX = 4;

    private VisualStabilityProbe() {
    }

    /**
     * Computes mean absolute RGB channel delta (0..255) between two raw frames
     * across {@code roi} (or the full frame when {@code roi} is null).
     * Returns {@link Double#POSITIVE_INFINITY} if either frame is null or
     * dimensions/formats do not match.
     */
    public static double meanPixelDelta(RawImageData first, RawImageData second, AreaData roi) {
        if (first == null || second == null) {
            return Double.POSITIVE_INFINITY;
        }
        int width = first.getWidth();
        int height = first.getHeight();
        if (width <= 0 || height <= 0 || width != second.getWidth() || height != second.getHeight()) {
            return Double.POSITIVE_INFINITY;
        }
        byte[] a = first.getData();
        byte[] b = second.getData();
        if (a == null || b == null || a.length != b.length) {
            return Double.POSITIVE_INFINITY;
        }
        int bpp = Math.max(3, a.length / (width * height));
        if (a.length < width * height * bpp) {
            return Double.POSITIVE_INFINITY;
        }

        int minX = 0;
        int minY = 0;
        int maxX = width - 1;
        int maxY = height - 1;
        if (roi != null) {
            minX = Math.max(0, Math.min(width - 1, roi.topLeft().getX()));
            minY = Math.max(0, Math.min(height - 1, roi.topLeft().getY()));
            maxX = Math.max(minX, Math.min(width - 1, roi.bottomRight().getX()));
            maxY = Math.max(minY, Math.min(height - 1, roi.bottomRight().getY()));
        }

        long diffSum = 0L;
        long samples = 0L;
        int stride = DEFAULT_STRIDE_PX;
        for (int y = minY; y <= maxY; y += stride) {
            int rowOffset = y * width * bpp;
            for (int x = minX; x <= maxX; x += stride) {
                int idx = rowOffset + x * bpp;
                int dr = Math.abs((a[idx] & 0xFF) - (b[idx] & 0xFF));
                int dg = Math.abs((a[idx + 1] & 0xFF) - (b[idx + 1] & 0xFF));
                int db = Math.abs((a[idx + 2] & 0xFF) - (b[idx + 2] & 0xFF));
                diffSum += (dr + dg + db);
                samples += 3L;
            }
        }
        return samples == 0L ? Double.POSITIVE_INFINITY : (double) diffSum / samples;
    }

    /** Returns true when the two frames differ by at most {@code maxMeanDelta}. */
    public static boolean isStable(RawImageData first, RawImageData second, AreaData roi, double maxMeanDelta) {
        return meanPixelDelta(first, second, roi) <= maxMeanDelta;
    }

    /**
     * Captures consecutive frames until two consecutive captures agree within
     * {@code maxMeanDelta} or {@code maxChecks} is exhausted.
     */
    public static StabilityResult awaitStableFrame(
            Supplier<RawImageData> captureSupplier,
            AreaData roi,
            double maxMeanDelta,
            int maxChecks,
            long pollIntervalMs,
            SleepHook sleepHook) {
        Objects.requireNonNull(captureSupplier, "captureSupplier");
        int checksLimit = Math.max(2, maxChecks);
        long startNs = System.nanoTime();

        RawImageData previous = captureSupplier.get();
        int frames = 1;
        double lastDelta = Double.POSITIVE_INFINITY;

        for (int i = 1; i < checksLimit; i++) {
            if (pollIntervalMs > 0L && sleepHook != null) {
                sleepHook.sleep(pollIntervalMs);
            }
            RawImageData current = captureSupplier.get();
            frames++;
            lastDelta = meanPixelDelta(previous, current, roi);
            if (lastDelta <= maxMeanDelta) {
                long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
                return new StabilityResult(true, current, lastDelta, elapsedMs, frames);
            }
            previous = current;
        }

        long elapsedMs = (System.nanoTime() - startNs) / 1_000_000L;
        return new StabilityResult(false, previous, lastDelta, elapsedMs, frames);
    }

    @FunctionalInterface
    public interface SleepHook {
        void sleep(long millis);
    }

    public record StabilityResult(
            boolean stable,
            RawImageData latestFrame,
            double meanDelta,
            long elapsedMs,
            int framesChecked) {
    }
}
