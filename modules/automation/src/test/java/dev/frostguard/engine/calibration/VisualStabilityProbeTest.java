package dev.frostguard.engine.calibration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

class VisualStabilityProbeTest {

    @Test
    void detectsTransitionChangeAndRecognizesSettledFrames() {
        RawImageData frameA = solidFrame(64, 64, 10);
        RawImageData frameB = solidFrame(64, 64, 120);
        RawImageData frameC = solidFrame(64, 64, 121);

        assertFalse(VisualStabilityProbe.isStable(frameA, frameB, null, 4.5));
        assertTrue(VisualStabilityProbe.isStable(frameB, frameC, null, 4.5));
    }

    @Test
    void respectsTargetRoiWhenIgnoringUnrelatedBackgroundMotion() {
        RawImageData first = solidFrame(64, 64, 20);
        RawImageData second = solidFrame(64, 64, 20);
        // Mutate only the bottom-right corner outside ROI (0,0)-(30,30)
        byte[] data = second.getData();
        for (int y = 40; y < 64; y++) {
            for (int x = 40; x < 64; x++) {
                int idx = (y * 64 + x) * 4;
                data[idx] = (byte) 240;
                data[idx + 1] = (byte) 240;
                data[idx + 2] = (byte) 240;
            }
        }

        assertTrue(VisualStabilityProbe.isStable(first, second, AreaData.of(0, 0, 30, 30), 2.0));
        assertFalse(VisualStabilityProbe.isStable(first, second, AreaData.of(40, 40, 63, 63), 2.0));
    }

    @Test
    void awaitStableFrameStopsImmediatelyOnceConsecutiveFramesSettle() {
        List<RawImageData> sequence = List.of(
                solidFrame(32, 32, 0),
                solidFrame(32, 32, 90),
                solidFrame(32, 32, 91),
                solidFrame(32, 32, 200));
        AtomicInteger idx = new AtomicInteger();

        VisualStabilityProbe.StabilityResult result = VisualStabilityProbe.awaitStableFrame(
                () -> sequence.get(idx.getAndIncrement()),
                null,
                4.5,
                4,
                0L,
                ms -> {});

        assertTrue(result.stable());
        assertEquals(3, result.framesChecked());
    }

    private static RawImageData solidFrame(int w, int h, int value) {
        byte[] data = new byte[w * h * 4];
        java.util.Arrays.fill(data, (byte) value);
        return RawImageData.capture(data, w, h, 32);
    }
}
