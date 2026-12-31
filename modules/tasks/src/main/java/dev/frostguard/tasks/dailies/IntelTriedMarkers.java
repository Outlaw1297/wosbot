package dev.frostguard.tasks.dailies;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

import java.util.ArrayList;
import java.util.List;

/**
 * Remembers Intel map markers already tapped this visit so an in-progress or
 * untappable hit is not selected again by the same strongest grayscale match.
 */
final class IntelTriedMarkers {

    /**
     * Beast/Survivor/Journey pins jitter a few pixels between captures. Pins for
     * distinct missions are farther apart on the Intel map than this radius.
     */
    static final int PROXIMITY_RADIUS_PX = 55;

    private final List<PointData> tried = new ArrayList<>();

    void reset() {
        tried.clear();
    }

    void mark(PointData point) {
        if (point == null || contains(point)) {
            return;
        }
        tried.add(new PointData(point));
    }

    /** Lets a marker that was only blocked by a full march queue be tried again. */
    void release(PointData point) {
        if (point == null) {
            return;
        }
        tried.removeIf(prior -> prior.manhattanDistanceTo(point) <= PROXIMITY_RADIUS_PX);
    }

    boolean contains(PointData point) {
        if (point == null) {
            return false;
        }
        for (PointData prior : tried) {
            if (prior.manhattanDistanceTo(point) <= PROXIMITY_RADIUS_PX) {
                return true;
            }
        }
        return false;
    }

    ImageSearchResultData firstUntouched(List<ImageSearchResultData> hits) {
        if (hits == null || hits.isEmpty()) {
            return null;
        }
        for (ImageSearchResultData hit : hits) {
            if (hit != null && hit.isFound() && !contains(hit.getPoint())) {
                return hit;
            }
        }
        return null;
    }

    int size() {
        return tried.size();
    }
}
