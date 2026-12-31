package dev.frostguard.engine.nav;

import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.OptionalInt;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.ImageConverter;

/** The horizontal tab strip of the world search panel. */
public final class WorldSearchStrip {

    public static final AreaData AREA = AreaData.of(1, 838, 715, 982);
    // Instant swipes do not move this strip, and long pulls skip tabs.
    public static final HorizontalStripSeeker.Config SEEK = new HorizontalStripSeeker.Config(
            AREA,
            new PointData(300, 913),
            new PointData(420, 913),
            new PointData(520, 913),
            new PointData(400, 913),
            700,
            700L,
            2,
            12);

    private static final int TOP_BAR_FROM = 852;
    private static final int TOP_BAR_TO = 870;
    private static final int BOTTOM_BAR_FROM = 953;
    private static final int BOTTOM_BAR_TO = 969;
    private static final int FOOT_Y = 966;
    private static final int FOOT_LENGTH = 11;
    private static final int HALF_WIDTH = 76;
    private static final int SELECTED_TOLERANCE = 30;
    private static final int MIN_CHANNEL = 230;

    public interface SelectionHost {
        void tap(ImageSearchResultData tab);

        void settle(long millis);

        RawImageData capture();

        ImageSearchResultData locate(RawImageData frame);

        void info(String message);
    }

    public static final AreaData OPEN_BUTTON = AreaData.of(25, 850, 67, 898);

    public interface OpenHost {
        void tapOpenButton();

        void settle(long millis);

        /** The open search panel covers the City/World toggle. */
        boolean mapToggleVisible();

        void info(String message);
    }

    private WorldSearchStrip() {
    }

    /**
     * Opens the world search panel. Returns false when the world map is still
     * shown after one retap, so callers do not swipe the map instead of the strip.
     */
    public static boolean open(OpenHost host) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            host.tapOpenButton();
            host.settle(2000L);
            if (!host.mapToggleVisible()) {
                return true;
            }
            host.settle(1000L);
            if (!host.mapToggleVisible()) {
                return true;
            }
            host.info("World search panel did not open after tap " + attempt + "/2");
        }
        return false;
    }

    /**
     * Taps a tab and confirms the selection brackets surround it. A tap on this
     * strip is sometimes ignored, so an unconfirmed selection is tapped once more.
     */
    public static boolean select(SelectionHost host, ImageSearchResultData tab, String label) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            host.tap(tab);
            host.settle(1000L);
            RawImageData frame = host.capture();
            if (frame == null) {
                return false;
            }
            tab = host.locate(frame);
            BufferedImage image = ImageConverter.toBufferedImage(frame);
            if (isSelected(image, tab)) {
                return true;
            }
            host.info(label + " tab was not selected after tap " + attempt + "/2. tab=" + tab
                    + " selectedX=" + selectedCenterX(image));
            if (!tab.isFound()) {
                break;
            }
        }
        return false;
    }

    /** Whether the white selection brackets surround the located tab. */
    public static boolean isSelected(BufferedImage frame, ImageSearchResultData tab) {
        if (tab == null || !tab.isFound() || tab.getPoint() == null) {
            return false;
        }
        OptionalInt center = selectedCenterX(frame);
        return center.isPresent() && Math.abs(center.getAsInt() - tab.getPoint().getX()) <= SELECTED_TOLERANCE;
    }

    /**
     * Center of the selected tab from its corner brackets. Either bracket is
     * enough, because one can be clipped at the screen edge.
     */
    public static OptionalInt selectedCenterX(BufferedImage frame) {
        if (frame == null || frame.getWidth() < 720 || frame.getHeight() <= BOTTOM_BAR_TO) {
            return OptionalInt.empty();
        }
        List<Integer> centers = new ArrayList<>();
        int start = -1;
        int last = -1;
        for (int x = 0; x <= 720; x++) {
            boolean bar = x < 720 && isBar(frame, x);
            if (bar) {
                if (start < 0) {
                    start = x;
                }
                last = x;
            } else if (start >= 0 && (x - last > 2 || x == 720)) {
                addCenter(frame, start, last, centers);
                start = -1;
            }
        }
        if (centers.isEmpty()) {
            return OptionalInt.empty();
        }
        int min = centers.stream().mapToInt(Integer::intValue).min().orElseThrow();
        int max = centers.stream().mapToInt(Integer::intValue).max().orElseThrow();
        return max - min <= 6 ? OptionalInt.of((min + max) / 2) : OptionalInt.empty();
    }

    private static void addCenter(BufferedImage frame, int left, int right, List<Integer> centers) {
        int width = right - left + 1;
        if (width < 4 || width > 13) {
            return;
        }
        int rightFoot = foot(frame, right + 1, right + FOOT_LENGTH);
        int leftFoot = foot(frame, left - FOOT_LENGTH, left - 1);
        if (rightFoot >= 8 && leftFoot < 4) {
            centers.add(left + HALF_WIDTH);
        } else if (leftFoot >= 8 && rightFoot < 4) {
            centers.add(right - HALF_WIDTH);
        }
    }

    private static boolean isBar(BufferedImage frame, int x) {
        return whiteRows(frame, x, TOP_BAR_FROM, TOP_BAR_TO) >= 14
                && whiteRows(frame, x, BOTTOM_BAR_FROM, BOTTOM_BAR_TO) >= 12;
    }

    private static int whiteRows(BufferedImage frame, int x, int from, int to) {
        int count = 0;
        for (int y = from; y <= to; y++) {
            if (isWhite(frame, x, y)) {
                count++;
            }
        }
        return count;
    }

    private static int foot(BufferedImage frame, int from, int to) {
        int count = 0;
        for (int x = Math.max(0, from); x <= Math.min(719, to); x++) {
            if (isWhite(frame, x, FOOT_Y) || isWhite(frame, x, FOOT_Y + 1)) {
                count++;
            }
        }
        return count;
    }

    private static boolean isWhite(BufferedImage frame, int x, int y) {
        int rgb = frame.getRGB(x, y);
        return ((rgb >> 16) & 0xFF) > MIN_CHANNEL && ((rgb >> 8) & 0xFF) > MIN_CHANNEL
                && (rgb & 0xFF) > MIN_CHANNEL;
    }
}
