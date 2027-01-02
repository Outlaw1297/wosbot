package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector;

/**
 * Locates Fire Crystal Tech and Flame Tech on a selected War Academy.
 *
 * <p>Details stays leftmost. Without Upgrade the next buttons are Fire Crystal
 * Tech and Flame Tech. Upgrade inserts a fourth button and shifts both trees
 * to the right. A 2027-01-01 city tap above those hexes missed both layouts.
 */
final class WarAcademyRadial {

    static final AreaData DETAILS_SEARCH = AreaData.of(60, 600, 660, 1100);
    static final int DETAILS_THRESHOLD = 85;

    private static final int LAYOUT_TOLERANCE = 12;
    private static final int BUTTON_RADIUS = 28;

    /**
     * Details anchors match the city building menu. Tree offsets were measured
     * on 720x1280 War Academy frames from 2027-01-01.
     */
    private enum Layout {
        FOUR(193, 814, 224, 65, 331, -3),
        THREE(235, 854, 124, 28, 248, -1);

        private final int detailsX;
        private final int detailsY;
        private final int fireOffsetX;
        private final int fireOffsetY;
        private final int flameOffsetX;
        private final int flameOffsetY;

        Layout(int detailsX, int detailsY, int fireOffsetX, int fireOffsetY,
                int flameOffsetX, int flameOffsetY) {
            this.detailsX = detailsX;
            this.detailsY = detailsY;
            this.fireOffsetX = fireOffsetX;
            this.fireOffsetY = fireOffsetY;
            this.flameOffsetX = flameOffsetX;
            this.flameOffsetY = flameOffsetY;
        }

        static Layout at(PointData details) {
            for (Layout layout : values()) {
                if (Math.abs(details.getX() - layout.detailsX) <= LAYOUT_TOLERANCE
                        && Math.abs(details.getY() - layout.detailsY) <= LAYOUT_TOLERANCE) {
                    return layout;
                }
            }
            return null;
        }

        PointData fireCrystal(PointData details) {
            return new PointData(details.getX() + fireOffsetX, details.getY() + fireOffsetY);
        }

        PointData flame(PointData details) {
            return new PointData(details.getX() + flameOffsetX, details.getY() + flameOffsetY);
        }
    }

    record Menu(boolean visible, PointData fireCrystal, PointData flameTech,
            boolean flameLocked, String evidence) {
        static Menu missing(String evidence) {
            return new Menu(false, null, null, false, evidence);
        }
    }

    private WarAcademyRadial() {
    }

    static Menu inspect(FurnacePanelDetector.Matcher matcher, BufferedImage frame) {
        ImageSearchResultData details = matcher.locate(
                TemplatesEnum.BUILDING_BUTTON_DETAILS, DETAILS_SEARCH, DETAILS_THRESHOLD);
        if (details == null || !details.isFound() || details.getPoint() == null) {
            return Menu.missing("details=" + details);
        }
        PointData anchor = details.getPoint();
        Layout layout = Layout.at(anchor);
        if (layout == null) {
            return Menu.missing("unmeasured layout; details=" + details);
        }
        PointData fireCrystal = layout.fireCrystal(anchor);
        PointData flameTech = layout.flame(anchor);
        String evidence = "layout=" + layout + "; details=" + details
                + "; fireCrystal=" + fireCrystal + "; flameTech=" + flameTech;
        if (!buttonPresent(frame, fireCrystal) || !buttonPresent(frame, flameTech)) {
            return Menu.missing(evidence + "; tree buttons were not under the measured slots");
        }
        boolean locked = looksLocked(frame, flameTech);
        return new Menu(true, fireCrystal, flameTech, locked, evidence + "; flameLocked=" + locked);
    }

    private static boolean buttonPresent(BufferedImage frame, PointData tap) {
        int hits = 0;
        for (int y = tap.getY() - BUTTON_RADIUS; y <= tap.getY() + BUTTON_RADIUS; y += 4) {
            for (int x = tap.getX() - BUTTON_RADIUS; x <= tap.getX() + BUTTON_RADIUS; x += 4) {
                if (!inside(frame, x, y)) {
                    continue;
                }
                int rgb = frame.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (isBlueHex(r, g, b) || isGreyHex(r, g, b)) {
                    hits++;
                }
            }
        }
        return hits >= 12;
    }

    private static boolean looksLocked(BufferedImage frame, PointData tap) {
        int grey = 0;
        int blue = 0;
        for (int y = tap.getY() - 12; y <= tap.getY() + 12; y += 3) {
            for (int x = tap.getX() - 12; x <= tap.getX() + 12; x += 3) {
                if (!inside(frame, x, y)) {
                    continue;
                }
                int rgb = frame.getRGB(x, y);
                int r = (rgb >> 16) & 0xFF;
                int g = (rgb >> 8) & 0xFF;
                int b = rgb & 0xFF;
                if (isGreyHex(r, g, b)) {
                    grey++;
                } else if (isBlueHex(r, g, b)) {
                    blue++;
                }
            }
        }
        return grey > blue && grey >= 6;
    }

    private static boolean isBlueHex(int r, int g, int b) {
        return b > 140 && g > 100 && b > r + 30 && g > r + 8 && r < 190;
    }

    private static boolean isGreyHex(int r, int g, int b) {
        return Math.abs(r - g) < 16 && Math.abs(g - b) < 16 && r >= 90 && r <= 180;
    }

    private static boolean inside(BufferedImage frame, int x, int y) {
        return frame != null && x >= 0 && y >= 0 && x < frame.getWidth() && y < frame.getHeight();
    }
}
