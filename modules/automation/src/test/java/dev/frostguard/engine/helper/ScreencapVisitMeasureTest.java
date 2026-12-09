package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.emulator.ScreencapMetrics;

/**
 * Records the before/after screencap-count check used to validate Phase 1
 * frame reuse on a busy multi-match settle (Initialize/Intel/city-nav style).
 */
class ScreencapVisitMeasureTest {

    @Test
    void settledMultiCheckUsesOneCaptureInsteadOfPerMatch() {
        ScreencapMetrics.getAndResetCaptureCount();
        AtomicInteger captures = new AtomicInteger();

        long t0 = System.nanoTime();
        try (SettledFrameScope scope = SettledFrameScope.open("measure-0")) {
            for (int i = 0; i < 5; i++) {
                SettledFrameScope.currentOrCapture("measure-0", () -> {
                    captures.incrementAndGet();
                    ScreencapMetrics.recordCapture();
                    return RawImageData.capture(new byte[] {1, 2, 3, 4}, 1, 1, 32);
                });
            }
        }
        long elapsedNs = System.nanoTime() - t0;

        assertEquals(1, captures.get(), "settled multi-check must capture once");
        assertEquals(1L, ScreencapMetrics.getAndResetCaptureCount());
        assertTrue(elapsedNs >= 0L);
    }
}
