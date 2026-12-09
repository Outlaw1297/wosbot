package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;

class SettledFrameScopeTest {

    @Test
    void reusesOneCaptureUntilInvalidated() {
        AtomicInteger captures = new AtomicInteger();
        try (SettledFrameScope scope = SettledFrameScope.open("0")) {
            RawImageData first = SettledFrameScope.currentOrCapture("0", () -> {
                captures.incrementAndGet();
                return RawImageData.capture(new byte[] {1, 2, 3, 4}, 1, 1, 32);
            });
            RawImageData second = SettledFrameScope.currentOrCapture("0", () -> {
                captures.incrementAndGet();
                return RawImageData.capture(new byte[] {5, 6, 7, 8}, 1, 1, 32);
            });
            assertSame(first, second);
            assertEquals(1, captures.get());

            SettledFrameScope.invalidateCurrent();
            RawImageData third = SettledFrameScope.currentOrCapture("0", () -> {
                captures.incrementAndGet();
                return RawImageData.capture(new byte[] {9, 10, 11, 12}, 1, 1, 32);
            });
            assertNotSame(first, third);
            assertEquals(2, captures.get());
        }
    }

    @Test
    void withoutScopeAlwaysCaptures() {
        AtomicInteger captures = new AtomicInteger();
        SettledFrameScope.currentOrCapture("0", () -> {
            captures.incrementAndGet();
            return RawImageData.capture(new byte[] {1, 2, 3, 4}, 1, 1, 32);
        });
        SettledFrameScope.currentOrCapture("0", () -> {
            captures.incrementAndGet();
            return RawImageData.capture(new byte[] {5, 6, 7, 8}, 1, 1, 32);
        });
        assertEquals(2, captures.get());
    }
}
