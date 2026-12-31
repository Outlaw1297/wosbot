package dev.frostguard.engine.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.SettledFrameScope;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class FrameEpochGuardTest {

    @AfterEach
    void cleanup() {
        FrameEpochGuard.resetAll();
    }

    @Test
    void inputDispatchAdvancesEpochAndInvalidatesSettledFrame() {
        String device = "dev-epoch-1";
        AtomicInteger captures = new AtomicInteger();

        try (SettledFrameScope ignored = SettledFrameScope.open(device)) {
            RawImageData first = SettledFrameScope.currentOrCapture(device, () -> {
                captures.incrementAndGet();
                return dummyFrame(10);
            });
            RawImageData reused = SettledFrameScope.currentOrCapture(device, () -> {
                captures.incrementAndGet();
                return dummyFrame(20);
            });
            assertSame(first, reused);
            assertEquals(1, captures.get());
            assertTrue(FrameEpochGuard.isLastCaptureCurrent(device));

            long epochAfterTap = FrameEpochGuard.onInputDispatched(device);
            assertEquals(1L, epochAfterTap);
            assertFalse(FrameEpochGuard.isLastCaptureCurrent(device));
            assertFalse(FrameEpochGuard.isFrameCurrent(device, 0L));

            RawImageData postTap = SettledFrameScope.currentOrCapture(device, () -> {
                captures.incrementAndGet();
                return dummyFrame(30);
            });
            assertNotSame(first, postTap);
            assertEquals(2, captures.get());
            assertTrue(FrameEpochGuard.isLastCaptureCurrent(device));
        }
    }

    @Test
    void epochsAreIsolatedPerDevice() {
        FrameEpochGuard.recordCapture("dev-a", FrameEpochGuard.currentEpoch("dev-a"));
        FrameEpochGuard.recordCapture("dev-b", FrameEpochGuard.currentEpoch("dev-b"));

        FrameEpochGuard.onInputDispatched("dev-a");

        assertFalse(FrameEpochGuard.isLastCaptureCurrent("dev-a"));
        assertTrue(FrameEpochGuard.isLastCaptureCurrent("dev-b"));
    }

    @Test
    void inputIsUnsettledOnlyOnTheDeviceThatJustReceivedIt() {
        assertTrue(FrameEpochGuard.isInputSettled("dev-a", 1_500L));

        FrameEpochGuard.onInputDispatched("dev-a");

        assertFalse(FrameEpochGuard.isInputSettled("dev-a", 60_000L));
        assertTrue(FrameEpochGuard.isInputSettled("dev-a", 0L));
        assertTrue(FrameEpochGuard.isInputSettled("dev-b", 60_000L));
    }

    private static RawImageData dummyFrame(int fill) {
        byte[] data = new byte[16 * 16 * 4];
        java.util.Arrays.fill(data, (byte) fill);
        return RawImageData.capture(data, 16, 16, 32);
    }
}
