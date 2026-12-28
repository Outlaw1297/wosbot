package dev.frostguard.engine.helper;

import java.util.ArrayList;
import java.util.List;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.HorizontalStripSeeker;

/**
 * Layout of the Events and Deals tab strip on a 720x1280 frame. Tabs are about
 * 200px apart, separated by narrow dark gaps, and clipped at x=32 and x=687.
 * At either end the last tab stops about 7px short of that clip line.
 */
final class EventTabStrip implements HorizontalStripSeeker.Layout {

    static final EventTabStrip INSTANCE = new EventTabStrip();

    private static final int CLIP_LEFT = 32;
    private static final int CLIP_RIGHT = 687;
    private static final int[] GAP_ROWS = {115, 130, 145, 160, 175};
    private static final int GAP_CLEARANCE = 30;
    private static final int EDGE_CLEARANCE = 50;
    private static final int[] RETRY_OFFSETS = {0, 70, -70, 140, -140};
    private static final int[] RETRY_ROWS = {0, 165, 125, 150, 135};

    private EventTabStrip() { }

    @Override
    public boolean continues(RawImageData frame, HorizontalStripSeeker.Direction direction) {
        EventDialogBlocker.FrameSampler sampler = strip(frame);
        if (sampler == null) {
            return false;
        }
        boolean left = direction == HorizontalStripSeeker.Direction.LEFT;
        int x0 = left ? CLIP_LEFT + 1 : CLIP_RIGHT - 4;
        int filled = 0;
        int samples = 0;
        for (int x = x0; x < x0 + 4; x++) {
            for (int y = 120; y < 180; y += 4) {
                samples++;
                if (!isBackground(sampler.rgb(x, y))) {
                    filled++;
                }
            }
        }
        return filled * 2 >= samples || hasOverflowBadge(sampler, left ? 24 : 662);
    }

    @Override
    public PointData origin(RawImageData frame, PointData from, PointData to, int attempt) {
        EventDialogBlocker.FrameSampler sampler = strip(frame);
        if (sampler == null) {
            return from;
        }
        List<Integer> gaps = gaps(sampler);
        int travel = to.getX() - from.getX();
        int min = Math.max(CLIP_LEFT + EDGE_CLEARANCE, CLIP_LEFT + EDGE_CLEARANCE - travel);
        int max = Math.min(CLIP_RIGHT - EDGE_CLEARANCE, CLIP_RIGHT - EDGE_CLEARANCE - travel);
        int index = Math.floorMod(attempt, RETRY_OFFSETS.length);
        int preferred = Math.max(min, Math.min(max, from.getX() + RETRY_OFFSETS[index]));
        int y = index == 0 ? from.getY() : RETRY_ROWS[index];
        for (int distance = 0; distance <= max - min; distance++) {
            for (int x : new int[] {preferred - distance, preferred + distance}) {
                if (x >= min && x <= max && clearOfGaps(gaps, x)) {
                    return new PointData(x, y);
                }
            }
        }
        return from;
    }

    static boolean isVisible(RawImageData frame) {
        EventDialogBlocker.FrameSampler sampler = strip(frame);
        return sampler != null && !gaps(sampler).isEmpty();
    }

    private static EventDialogBlocker.FrameSampler strip(RawImageData frame) {
        EventDialogBlocker.FrameSampler sampler = EventDialogBlocker.FrameSampler.of(frame);
        if (sampler == null || !isBackground(sampler.rgb(10, 130)) || !isBackground(sampler.rgb(710, 130))) {
            return null;
        }
        return sampler;
    }

    private static List<Integer> gaps(EventDialogBlocker.FrameSampler sampler) {
        List<Integer> gaps = new ArrayList<>();
        int start = -1;
        for (int x = CLIP_LEFT; x <= CLIP_RIGHT + 1; x++) {
            boolean gap = x <= CLIP_RIGHT && isGapColumn(sampler, x);
            if (gap && start < 0) {
                start = x;
            } else if (!gap && start >= 0) {
                gaps.add((start + x - 1) / 2);
                start = -1;
            }
        }
        return gaps;
    }

    private static boolean isGapColumn(EventDialogBlocker.FrameSampler sampler, int x) {
        for (int y : GAP_ROWS) {
            if (!isBackground(sampler.rgb(x, y))) {
                return false;
            }
        }
        return true;
    }

    private static boolean clearOfGaps(List<Integer> gaps, int x) {
        for (int gap : gaps) {
            if (Math.abs(gap - x) < GAP_CLEARANCE) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasOverflowBadge(EventDialogBlocker.FrameSampler sampler, int x0) {
        int red = 0;
        for (int x = x0; x < x0 + 34; x += 2) {
            for (int y = 111; y < 146; y += 2) {
                int rgb = sampler.rgb(x, y);
                if (((rgb >> 16) & 0xFF) > 200 && ((rgb >> 8) & 0xFF) < 70 && (rgb & 0xFF) < 70) {
                    red++;
                }
            }
        }
        return red > 100;
    }

    private static boolean isBackground(int rgb) {
        return Math.abs(((rgb >> 16) & 0xFF) - 13) < 10
                && Math.abs(((rgb >> 8) & 0xFF) - 28) < 12
                && Math.abs((rgb & 0xFF) - 64) < 16;
    }
}
