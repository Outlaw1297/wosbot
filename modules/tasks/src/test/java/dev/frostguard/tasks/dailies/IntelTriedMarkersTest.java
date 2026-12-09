package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

class IntelTriedMarkersTest {

    @Test
    void rejectsNearbyRetapsButAllowsDistantPins() {
        IntelTriedMarkers tried = new IntelTriedMarkers();
        tried.mark(new PointData(200, 400));

        assertTrue(tried.contains(new PointData(210, 405)));
        assertFalse(tried.contains(new PointData(320, 520)));
    }

    @Test
    void firstUntouchedSkipsAlreadyTriedHits() {
        IntelTriedMarkers tried = new IntelTriedMarkers();
        ImageSearchResultData first = hit(200, 400);
        ImageSearchResultData second = hit(360, 540);
        tried.mark(first.getPoint());

        assertSame(second, tried.firstUntouched(List.of(first, second)));
        tried.mark(second.getPoint());
        assertNull(tried.firstUntouched(List.of(first, second)));
    }

    @Test
    void resetClearsVisitMemory() {
        IntelTriedMarkers tried = new IntelTriedMarkers();
        tried.mark(new PointData(100, 100));
        assertEquals(1, tried.size());

        tried.reset();

        assertEquals(0, tried.size());
        assertFalse(tried.contains(new PointData(100, 100)));
    }

    private static ImageSearchResultData hit(int x, int y) {
        return new ImageSearchResultData(true, new PointData(x, y), 0.95);
    }
}
