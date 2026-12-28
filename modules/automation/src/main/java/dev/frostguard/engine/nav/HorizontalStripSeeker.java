package dev.frostguard.engine.nav;

import java.util.Objects;
import java.util.function.Supplier;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.ImageRegionStability;

/**
 * Rewinds a horizontal icon/tab strip to its left edge, then walks right by a
 * fixed timed pull until the target appears or the strip stops changing.
 * Instant default swipes are ignored by several Whiteout Survival carousels.
 */
public final class HorizontalStripSeeker {

    public record Config(
            AreaData stripArea,
            PointData leftFrom,
            PointData leftTo,
            PointData rightFrom,
            PointData rightTo,
            int durationMs,
            long settleMs,
            int edgeStableConfirmations,
            int maxSwipesPerDirection) {
        public Config {
            Objects.requireNonNull(stripArea, "stripArea");
            Objects.requireNonNull(leftFrom, "leftFrom");
            Objects.requireNonNull(leftTo, "leftTo");
            Objects.requireNonNull(rightFrom, "rightFrom");
            Objects.requireNonNull(rightTo, "rightTo");
            if (durationMs <= 0) {
                throw new IllegalArgumentException("durationMs must be positive");
            }
            if (settleMs < 0) {
                throw new IllegalArgumentException("settleMs must be non-negative");
            }
            if (edgeStableConfirmations <= 0) {
                throw new IllegalArgumentException("edgeStableConfirmations must be positive");
            }
            if (maxSwipesPerDirection <= 0) {
                throw new IllegalArgumentException("maxSwipesPerDirection must be positive");
            }
        }
    }

    public interface Host {
        RawImageData captureStrip();

        void swipe(PointData from, PointData to, int durationMs);

        void settle(long settleMs);

        void debug(String message);
    }

    public enum Direction {
        LEFT("left"),
        RIGHT("right");

        private final String label;

        Direction(String label) {
            this.label = label;
        }
    }

    /** Strip-specific knowledge about where a swipe can start and whether the strip goes on. */
    public interface Layout {
        /** Whether the strip visibly continues past the viewport in this direction. */
        boolean continues(RawImageData frame, Direction direction);

        /** Start point for a swipe; {@code attempt} counts consecutive swipes that did not move it. */
        PointData origin(RawImageData frame, PointData from, PointData to, int attempt);
    }

    /** {@code complete} is false when a direction ended without reaching a confirmed edge. */
    public record Result(ImageSearchResultData target, boolean complete) { }

    static final int MAX_STALLED_SWIPES = 4;

    private HorizontalStripSeeker() { }

    public static ImageSearchResultData seek(
            Host host,
            Config config,
            String label,
            Supplier<ImageSearchResultData> locate) {
        return seek(host, config, null, label, locate).target();
    }

    public static Result seek(
            Host host,
            Config config,
            Layout layout,
            String label,
            Supplier<ImageSearchResultData> locate) {
        Objects.requireNonNull(host, "host");
        Objects.requireNonNull(config, "config");
        Objects.requireNonNull(label, "label");
        Objects.requireNonNull(locate, "locate");

        ImageSearchResultData found = locate.get();
        if (found.isFound()) {
            return new Result(found, true);
        }

        Result left = swipeUntilEdgeOrFound(
                host, config, layout, label, Direction.LEFT, config.leftFrom(), config.leftTo(), locate);
        if (left.target().isFound()) {
            return left;
        }
        Result right = swipeUntilEdgeOrFound(
                host, config, layout, label, Direction.RIGHT, config.rightFrom(), config.rightTo(), locate);
        if (right.target().isFound()) {
            return right;
        }
        return new Result(right.target(), left.complete() && right.complete());
    }

    private static Result swipeUntilEdgeOrFound(
            Host host,
            Config config,
            Layout layout,
            String label,
            Direction direction,
            PointData from,
            PointData to,
            Supplier<ImageSearchResultData> locate) {
        String name = direction.label;
        int stableConfirmations = 0;
        int stalls = 0;
        ImageSearchResultData found = ImageSearchResultData.miss();
        int swipe = 0;
        while (swipe < config.maxSwipesPerDirection()) {
            swipe++;
            RawImageData before = host.captureStrip();
            PointData start = from;
            PointData end = to;
            if (layout != null) {
                start = layout.origin(before, from, to, stalls + stableConfirmations);
                end = new PointData(start.getX() + to.getX() - from.getX(),
                        start.getY() + to.getY() - from.getY());
            }
            host.debug(label + " " + name + " swipe " + swipe + "/"
                    + config.maxSwipesPerDirection()
                    + " durationMs=" + config.durationMs());
            host.swipe(start, end, config.durationMs());
            host.settle(config.settleMs());

            found = locate.get();
            if (found.isFound()) {
                host.debug(label + " found during " + name + " seek after swipe " + swipe);
                return new Result(found, true);
            }

            RawImageData after = host.captureStrip();
            boolean unchanged = before != null && after != null
                    && ImageRegionStability.unchanged(before, after, config.stripArea());
            if (unchanged && layout != null && layout.continues(after, direction)) {
                stalls++;
                host.debug(label + " strip did not move although it continues " + name + " ("
                        + stalls + "/" + MAX_STALLED_SWIPES + ") from=" + start.getX() + "," + start.getY());
                if (stalls >= MAX_STALLED_SWIPES) {
                    return new Result(found, false);
                }
                // A swallowed swipe says nothing about the strip length, so it is not charged.
                swipe--;
            } else if (unchanged) {
                stableConfirmations++;
                host.debug(label + " strip unchanged after " + name + " swipe ("
                        + stableConfirmations + "/" + config.edgeStableConfirmations() + ")");
                if (stableConfirmations >= config.edgeStableConfirmations()) {
                    host.debug(label + " strip reached " + name + " edge");
                    return new Result(found, true);
                }
            } else {
                stableConfirmations = 0;
                stalls = 0;
            }
        }
        host.debug(label + " " + name + " seek hit swipe budget without a stable edge");
        return new Result(found, false);
    }
}
