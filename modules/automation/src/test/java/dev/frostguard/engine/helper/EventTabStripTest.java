package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.HorizontalStripSeeker.Direction;
import dev.frostguard.vision.match.ImageRegionStability;

class EventTabStripTest {

    private static final EventTabStrip STRIP = EventTabStrip.INSTANCE;

    @Test
    void parkedStripReadsAsStableDespiteAnimatedPageBelow() throws Exception {
        RawImageData first = frame("right-end-a-20261226.png");
        RawImageData second = frame("right-end-b-20261227.png");

        assertFalse(ImageRegionStability.unchanged(first, second, AreaData.of(0, 80, 720, 210)),
                "the fixture must reproduce the animated page that blocked edge detection");
        assertTrue(ImageRegionStability.unchanged(first, second, NavigationHelper.EVENT_TAB_STRIP_AREA));
    }

    @Test
    void recognizesTheRightEnd() throws Exception {
        RawImageData frame = frame("right-end-a-20261226.png");

        assertTrue(EventTabStrip.isVisible(frame));
        assertTrue(STRIP.continues(frame, Direction.LEFT));
        assertFalse(STRIP.continues(frame, Direction.RIGHT));
    }

    @Test
    void recognizesTheLeftEnd() throws Exception {
        RawImageData frame = frame("left-end-20261228.png");

        assertFalse(STRIP.continues(frame, Direction.LEFT));
        assertTrue(STRIP.continues(frame, Direction.RIGHT));
    }

    @Test
    void seesRemainingTabsWithoutAnOverflowBadge() throws Exception {
        assertTrue(STRIP.continues(frame("near-right-end-20261227.png"), Direction.RIGHT));
    }

    @Test
    void movesASwipeThatWouldStartInTheGapBetweenTabs() throws Exception {
        RawImageData frame = frame("gap-stall-20261228.png");

        PointData origin = STRIP.origin(frame, NavigationHelper.EVENT_TAB_RIGHT_FROM,
                NavigationHelper.EVENT_TAB_RIGHT_TO, 0);

        assertTrue(STRIP.continues(frame, Direction.RIGHT));
        assertTrue(Math.abs(origin.getX() - 502) >= 30, "origin " + origin.getX());
        assertEquals(NavigationHelper.EVENT_TAB_RIGHT_FROM.getY(), origin.getY());
    }

    @Test
    void keepsASwipeThatAlreadyStartsOnATab() throws Exception {
        PointData origin = STRIP.origin(frame("left-end-20261228.png"), NavigationHelper.EVENT_TAB_RIGHT_FROM,
                NavigationHelper.EVENT_TAB_RIGHT_TO, 0);

        assertEquals(NavigationHelper.EVENT_TAB_RIGHT_FROM.getX(), origin.getX());
    }

    @Test
    void retriesFromADifferentPointInsideTheStrip() throws Exception {
        RawImageData frame = frame("left-end-20261228.png");
        for (int attempt = 1; attempt < 4; attempt++) {
            PointData right = STRIP.origin(frame, NavigationHelper.EVENT_TAB_RIGHT_FROM,
                    NavigationHelper.EVENT_TAB_RIGHT_TO, attempt);
            PointData left = STRIP.origin(frame, NavigationHelper.EVENT_TAB_LEFT_FROM,
                    NavigationHelper.EVENT_TAB_LEFT_TO, attempt);

            assertNotEquals(NavigationHelper.EVENT_TAB_RIGHT_FROM.getX(), right.getX());
            assertTrue(right.getX() - 120 > 32 && right.getX() < 687);
            assertTrue(left.getX() > 32 && left.getX() + 120 < 687);
        }
    }

    @Test
    void leavesOtherScreensAlone() {
        RawImageData blank = RawImageData.capture(new byte[720 * 1280 * 4], 720, 1280, 32);

        assertFalse(EventTabStrip.isVisible(blank));
        assertFalse(STRIP.continues(blank, Direction.RIGHT));
        assertEquals(NavigationHelper.EVENT_TAB_RIGHT_FROM, STRIP.origin(blank,
                NavigationHelper.EVENT_TAB_RIGHT_FROM, NavigationHelper.EVENT_TAB_RIGHT_TO, 1));
    }

    private static RawImageData frame(String name) throws Exception {
        try (var stream = EventTabStripTest.class.getResourceAsStream("/navigation/event-strip/" + name)) {
            return EventDialogBlockerTest.rgbaFrame(ImageIO.read(Objects.requireNonNull(stream, name)));
        }
    }
}
