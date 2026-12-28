package dev.frostguard.tasks.economy;

import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.IntPredicate;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * Whether the Nomadic Merchant grid is on screen and uncovered. Any screen
 * without a gem on a price strip would otherwise look like a resource offer.
 */
final class NomadicMerchantGrid {

    enum View {
        /** The six cards are visible and nothing covers them. */
        CLEAR,
        /** The Nomadic Merchant tab is selected, but a tooltip covers part of the grid. */
        COVERED,
        /** A dialog dims the shop, or another screen is showing. */
        ELSEWHERE
    }

    /** Dark blue gaps between the cards and the empty strip below them. */
    private static final List<AreaData> GAPS = List.of(
            AreaData.of(244, 480, 256, 680),
            AreaData.of(465, 480, 477, 680),
            AreaData.of(244, 780, 256, 975),
            AreaData.of(465, 780, 477, 975),
            AreaData.of(100, 695, 620, 712),
            AreaData.of(100, 990, 620, 1040));
    /** Top edge of the selected Nomadic Merchant footer tab. */
    private static final AreaData SELECTED_TAB = AreaData.of(215, 1205, 390, 1215);
    private static final List<AreaData> NEIGHBOR_TABS = List.of(
            AreaData.of(20, 1265, 180, 1275),
            AreaData.of(420, 1265, 580, 1275));
    private static final double MIN_FILL = 0.8;

    private NomadicMerchantGrid() {
    }

    static View view(RawImageData frame) {
        if (frame == null) {
            return View.ELSEWHERE;
        }
        try {
            return view(ImageConverter.toBufferedImage(frame));
        } catch (RuntimeException unusableFrame) {
            return View.ELSEWHERE;
        }
    }

    static View view(BufferedImage image) {
        if (image.getWidth() < 720 || image.getHeight() < 1280
                || fill(image, SELECTED_TAB, NomadicMerchantGrid::isSelectedTab) < MIN_FILL) {
            return View.ELSEWHERE;
        }
        for (AreaData tab : NEIGHBOR_TABS) {
            if (fill(image, tab, NomadicMerchantGrid::isUnselectedTab) < MIN_FILL) {
                return View.ELSEWHERE;
            }
        }
        for (AreaData gap : GAPS) {
            if (fill(image, gap, NomadicMerchantGrid::isGridBackground) < MIN_FILL) {
                return View.COVERED;
            }
        }
        return View.CLEAR;
    }

    private static boolean isGridBackground(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return red < 60 && green > 40 && green < 110 && blue > 90 && blue < 170 && blue > green + 30;
    }

    private static boolean isSelectedTab(int rgb) {
        return ((rgb >> 16) & 0xff) > 210 && ((rgb >> 8) & 0xff) > 220 && (rgb & 0xff) > 220;
    }

    private static boolean isUnselectedTab(int rgb) {
        int red = (rgb >> 16) & 0xff;
        int green = (rgb >> 8) & 0xff;
        int blue = rgb & 0xff;
        return Math.abs(red - 107) < 25 && Math.abs(green - 159) < 25 && Math.abs(blue - 216) < 25;
    }

    private static double fill(BufferedImage image, AreaData area, IntPredicate matches) {
        int found = 0;
        int total = 0;
        for (int y = area.topLeft().getY(); y < area.bottomRight().getY(); y += 2) {
            for (int x = area.topLeft().getX(); x < area.bottomRight().getX(); x += 2) {
                total++;
                if (matches.test(image.getRGB(x, y))) {
                    found++;
                }
            }
        }
        return (double) found / total;
    }
}
