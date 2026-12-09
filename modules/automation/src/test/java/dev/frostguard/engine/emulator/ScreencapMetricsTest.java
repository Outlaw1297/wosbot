package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class ScreencapMetricsTest {

    @Test
    void recordsAndResetsCaptureCounts() {
        ScreencapMetrics.getAndResetCaptureCount();
        ScreencapMetrics.recordCapture();
        ScreencapMetrics.recordCapture();
        ScreencapMetrics.recordCapture();

        assertEquals(3L, ScreencapMetrics.captureCount());
        assertEquals(3L, ScreencapMetrics.getAndResetCaptureCount());
        assertEquals(0L, ScreencapMetrics.captureCount());
    }
}
