package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class CityUpgradeActionTest {

    @Test
    void tapsTheMiddleHexWhenTheGuideHandCoversTheArrow() throws IOException {
        PointData action = CityUpgradeAction.locate(frame("/city/city-upgrade-action-20261109.png"));

        assertTrue(action.getX() >= 340 && action.getX() <= 380, action.toString());
        assertTrue(action.getY() >= 830 && action.getY() <= 880, action.toString());
        assertFalse(CityUpgradeAction.isBusyConstructionRow(frame("/city/city-upgrade-action-20261109.png")));
    }

    @Test
    void usesTheUncoveredHexesWhenTheMiddleOneIsLower() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 190, 810, 273, 881, 0x508CD2);
        fill(frame, 320, 840, 403, 911, 0x508CD2);
        fill(frame, 450, 810, 533, 881, 0x508CD2);

        PointData action = CityUpgradeAction.locate(frame);

        assertTrue(action.getX() >= 340 && action.getX() <= 380, action.toString());
        assertTrue(action.getY() >= 830 && action.getY() <= 860, action.toString());
    }

    @Test
    void tapsBetweenTheOuterHexesWhenTheFingerRemovesTheMiddle() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 190, 810, 273, 881, 0x508CD2);
        fill(frame, 450, 810, 533, 881, 0x508CD2);

        PointData action = CityUpgradeAction.locate(frame);

        assertTrue(action.getX() >= 340 && action.getX() <= 380, action.toString());
        assertTrue(action.getY() >= 830 && action.getY() <= 860, action.toString());
    }

    @Test
    void tapsUpgradeWhenTheTrainHexIsWidenedByTheVehicle() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 160, 810, 237, 887, 0x508CD2);
        fill(frame, 280, 840, 357, 917, 0x508CD2);
        fill(frame, 400, 810, 477, 887, 0x508CD2);
        fill(frame, 478, 830, 537, 841, 0x508CD2);

        PointData action = CityUpgradeAction.locate(frame);

        assertTrue(action.getX() >= 300 && action.getX() <= 340, action.toString());
        assertTrue(action.getY() >= 830 && action.getY() <= 870, action.toString());
        assertFalse(CityUpgradeAction.isBusyConstructionRow(frame));
    }

    @Test
    void doesNotTapFinishOrSpeedupOnABusyFourHexRow() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 160, 820, 237, 897, 0x508CD2);
        fill(frame, 270, 855, 347, 932, 0x508CD2);
        fill(frame, 380, 855, 457, 932, 0x508CD2);
        fill(frame, 482, 820, 559, 897, 0x508CD2);

        assertNull(CityUpgradeAction.locate(frame));
        assertTrue(CityUpgradeAction.isBusyConstructionRow(frame));
    }

    @Test
    void tapsUpgradeWhenOuterHexesAreStaggeredLikeWarAcademy() {
        // Amanda 2026-12-13: Details ~y819, Upgrade/Fire Crystal ~y880–883.
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 160, 790, 237, 867, 0x508CD2);
        fill(frame, 270, 845, 347, 922, 0x508CD2);
        fill(frame, 390, 840, 467, 917, 0x508CD2);

        PointData action = CityUpgradeAction.locate(frame);

        assertTrue(action != null, "expected Upgrade tap");
        assertTrue(action.getX() >= 280 && action.getX() <= 340, action.toString());
        assertTrue(action.getY() >= 820 && action.getY() <= 900, action.toString());
        assertFalse(CityUpgradeAction.isBusyConstructionRow(frame));
    }

    @Test
    void splitsHandMergedStorehouseRadialFromEveningFrame() throws IOException {
        PointData action = CityUpgradeAction.locate(
                frame("/city/storehouse-upgrade-radial-hand-20261214.png"));
        assertTrue(action != null, "Storehouse radial under the guide hand must still yield Upgrade");
        assertTrue(action.getX() >= 300 && action.getX() <= 450, action.toString());
        assertTrue(action.getY() >= 820 && action.getY() <= 920, action.toString());
        assertFalse(CityUpgradeAction.isBusyConstructionRow(
                frame("/city/storehouse-upgrade-radial-hand-20261214.png")));
    }

    @Test
    void findsWarAcademyUpgradeOnEveningRadialCrop() throws IOException {
        PointData action = CityUpgradeAction.locate(
                frame("/city/war-academy-upgrade-radial-hand-20261214.png"));
        assertTrue(action != null, "War Academy radial must yield Upgrade");
        assertTrue(action.getX() >= 250 && action.getX() <= 360, action.toString());
        assertFalse(CityUpgradeAction.isBusyConstructionRow(
                frame("/city/war-academy-upgrade-radial-hand-20261214.png")));
    }

    @Test
    void anActiveBuildingCountdownIsNotAnUpgrade() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 330, 658, 420, 676, 0xF2F2F2);

        assertNull(CityUpgradeAction.locate(frame));
        assertTrue(CityUpgradeAction.isBusyConstructionRow(frame));
    }

    @Test
    void ignoresACityWithoutTheActionRow() throws IOException {
        assertNull(CityUpgradeAction.locate(frame("/city/furnace-detail-upgrade-20260927.png")));
        assertNull(CityUpgradeAction.locate(frame("/city/city-upgrade-marker-20261109.png")));
        assertFalse(CityUpgradeAction.isBusyConstructionRow(frame("/city/furnace-detail-upgrade-20260927.png")));
        assertFalse(CityUpgradeAction.isBusyConstructionRow(frame("/city/city-upgrade-marker-20261109.png")));
    }

    private static void fill(BufferedImage frame, int x0, int y0, int x1, int y1, int rgb) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                frame.setRGB(x, y, rgb);
            }
        }
    }

    private static BufferedImage frame(String path) throws IOException {
        try (InputStream stream = CityUpgradeActionTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, path));
        }
    }
}
