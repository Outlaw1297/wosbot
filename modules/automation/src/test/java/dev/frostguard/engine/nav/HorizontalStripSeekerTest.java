package dev.frostguard.engine.nav;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;

class HorizontalStripSeekerTest {

    @Test
    void returnsImmediatelyWhenAlreadyVisible() {
        RecordingHost host = new RecordingHost();
        ImageSearchResultData hit = ImageSearchResultData.hit(10, 10, 95, 40, 20);
        ImageSearchResultData found = HorizontalStripSeeker.seek(
                host,
                sampleConfig(),
                "strip",
                () -> hit);
        assertTrue(found.isFound());
        assertEquals(0, host.swipes.size());
    }

    @Test
    void rewindsLeftThenWalksRightUntilFound() {
        // Identical frames end the left seek after two stable edge confirmations.
        RecordingHost host = new RecordingHost(true);
        AtomicInteger attempts = new AtomicInteger();
        ImageSearchResultData found = HorizontalStripSeeker.seek(
                host,
                sampleConfig(),
                "strip",
                () -> {
                    int n = attempts.incrementAndGet();
                    // miss: initial + 2 left settles; hit on first right settle
                    if (n >= 4) {
                        return ImageSearchResultData.hit(12, 12, 96, 40, 20);
                    }
                    return ImageSearchResultData.miss();
                });
        assertTrue(found.isFound());
        assertEquals(3, host.swipes.size());
        assertEquals("left", host.swipes.get(0));
        assertEquals("left", host.swipes.get(1));
        assertEquals("right", host.swipes.get(2));
    }

    @Test
    void stopsAtStableLeftEdgeWithoutFindingTarget() {
        RecordingHost host = new RecordingHost(true);
        ImageSearchResultData found = HorizontalStripSeeker.seek(
                host,
                sampleConfig(),
                "strip",
                ImageSearchResultData::miss);
        assertTrue(!found.isFound());
        // two left swipes that leave the strip unchanged end the left seek
        assertEquals(2, host.swipes.stream().filter("left"::equals).count());
    }

    @Test
    void retriesASwallowedSwipeFromAnotherOriginWhileTheStripContinues() {
        RecordingHost host = new RecordingHost(true);
        AtomicInteger locates = new AtomicInteger();
        HorizontalStripSeeker.Layout layout = new HorizontalStripSeeker.Layout() {
            @Override
            public boolean continues(RawImageData frame, HorizontalStripSeeker.Direction direction) {
                return direction == HorizontalStripSeeker.Direction.RIGHT;
            }

            @Override
            public PointData origin(RawImageData frame, PointData from, PointData to, int attempt) {
                return new PointData(from.getX() - attempt * 40, from.getY());
            }
        };

        HorizontalStripSeeker.Result result = HorizontalStripSeeker.seek(
                host, sampleConfig(), layout, "strip",
                () -> locates.incrementAndGet() >= 6
                        ? ImageSearchResultData.hit(12, 12, 96, 40, 20)
                        : ImageSearchResultData.miss());

        assertTrue(result.target().isFound());
        assertTrue(result.complete());
        assertEquals(List.of(80, 40, 630, 590, 550), host.origins);
    }

    @Test
    void reportsAnIncompleteSearchWhenTheStripStaysStuckBeforeItsEnd() {
        RecordingHost host = new RecordingHost(true);
        HorizontalStripSeeker.Layout layout = new HorizontalStripSeeker.Layout() {
            @Override
            public boolean continues(RawImageData frame, HorizontalStripSeeker.Direction direction) {
                return direction == HorizontalStripSeeker.Direction.RIGHT;
            }

            @Override
            public PointData origin(RawImageData frame, PointData from, PointData to, int attempt) {
                return from;
            }
        };

        HorizontalStripSeeker.Result result = HorizontalStripSeeker.seek(
                host, sampleConfig(), layout, "strip", ImageSearchResultData::miss);

        assertFalse(result.target().isFound());
        assertFalse(result.complete());
        assertEquals(HorizontalStripSeeker.MAX_STALLED_SWIPES,
                host.swipes.stream().filter("right"::equals).count());
    }

    @Test
    void reportsACompleteSearchAfterBothEdges() {
        HorizontalStripSeeker.Result result = HorizontalStripSeeker.seek(
                new RecordingHost(true), sampleConfig(), null, "strip", ImageSearchResultData::miss);

        assertFalse(result.target().isFound());
        assertTrue(result.complete());
    }

    @Test
    void reportsAnIncompleteSearchWhenTheSwipeBudgetRunsOut() {
        RecordingHost host = new RecordingHost() {
            @Override
            public RawImageData captureStrip() {
                return null;
            }
        };

        HorizontalStripSeeker.Result result = HorizontalStripSeeker.seek(
                host, sampleConfig(), null, "strip", ImageSearchResultData::miss);

        assertFalse(result.complete());
    }

    private static HorizontalStripSeeker.Config sampleConfig() {
        return new HorizontalStripSeeker.Config(
                AreaData.of(0, 80, 720, 210),
                new PointData(80, 120),
                new PointData(578, 130),
                new PointData(630, 143),
                new PointData(280, 143),
                250,
                0L,
                2,
                4);
    }

    private static class RecordingHost implements HorizontalStripSeeker.Host {
        private final List<String> swipes = new ArrayList<>();
        private final List<Integer> origins = new ArrayList<>();
        private final boolean identicalFrames;
        private final byte[] pixels = new byte[720 * 210 * 4];

        private RecordingHost() {
            this(false);
        }

        private RecordingHost(boolean identicalFrames) {
            this.identicalFrames = identicalFrames;
        }

        @Override
        public RawImageData captureStrip() {
            if (!identicalFrames) {
                // mutate one byte so consecutive captures differ until tests force stability
                pixels[swipes.size() % pixels.length] = (byte) (swipes.size() + 1);
            }
            return RawImageData.capture(pixels.clone(), 720, 210, 32);
        }

        @Override
        public void swipe(PointData from, PointData to, int durationMs) {
            swipes.add(from.getX() < to.getX() ? "left" : "right");
            origins.add(from.getX());
        }

        @Override
        public void settle(long settleMs) {
        }

        @Override
        public void debug(String message) {
        }
    }
}
