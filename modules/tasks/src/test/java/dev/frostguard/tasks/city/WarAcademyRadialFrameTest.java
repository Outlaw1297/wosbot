package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.FurnacePanelDetector.Matcher;
import dev.frostguard.tasks.city.WarAcademyRadial.Menu;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class WarAcademyRadialFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void tapsTheThreeButtonWarAcademyTrees() throws IOException {
        Menu menu = inspect("/war-academy/war-academy-radial-three-20270101.png");

        assertTrue(menu.visible(), menu.evidence());
        assertNear(menu.fireCrystal(), 359, 882, menu.evidence());
        assertNear(menu.flameTech(), 483, 853, menu.evidence());
        assertFalse(menu.flameLocked(), menu.evidence());
    }

    @Test
    void tapsTheFourButtonWarAcademyTreesAndSeesLockedFlameTech() throws IOException {
        Menu menu = inspect("/war-academy/war-academy-radial-four-20270101.png");

        assertTrue(menu.visible(), menu.evidence());
        assertNear(menu.fireCrystal(), 417, 879, menu.evidence());
        assertNear(menu.flameTech(), 524, 811, menu.evidence());
        assertTrue(menu.flameLocked(), menu.evidence());
    }

    @Test
    void tapsTreesOnTheSavedUpgradeRadial() throws IOException {
        Menu menu = inspect("/city/war-academy-upgrade-radial-hand-20261214.png");

        assertTrue(menu.visible(), menu.evidence());
        assertNear(menu.fireCrystal(), 417, 879, menu.evidence());
        assertNear(menu.flameTech(), 524, 811, menu.evidence());
        assertTrue(menu.flameLocked(), menu.evidence());
    }

    @Test
    void ignoresACityViewWithoutTheWarAcademyRadial() throws IOException {
        Menu menu = inspect("/war-academy/war-academy-city-unselected-20270101.png");

        assertFalse(menu.visible(), menu.evidence());
    }

    @Test
    void retriesAnUnreadableRadialWithoutTreatingItAsLocked() {
        LocalDateTime now = LocalDateTime.of(2027, 1, 1, 16, 0);
        assertEquals(now.plusMinutes(5), WarAcademyResearchRoutine.nextCheckWhenEntryFailed(now));
        assertEquals(now.plusHours(1), WarAcademyResearchRoutine.nextCheckWhenFlameLocked(now));
    }

    private static void assertNear(PointData tap, int x, int y, String evidence) {
        assertTrue(tap != null && Math.abs(tap.getX() - x) <= 8 && Math.abs(tap.getY() - y) <= 8,
                evidence + "; tap=" + tap);
    }

    private static Menu inspect(String resource) throws IOException {
        byte[] encoded = bytes(resource);
        BufferedImage frame = ImageIO.read(new ByteArrayInputStream(encoded));
        return WarAcademyRadial.inspect(matcher(encoded), frame);
    }

    private static Matcher matcher(byte[] encoded) {
        return (template, area, threshold) -> OpenCvPatternLocator.locatePattern(
                encoded, template, area.topLeft(), area.bottomRight(), threshold);
    }

    private static byte[] bytes(String resource) throws IOException {
        try (InputStream stream = WarAcademyRadialFrameTest.class.getResourceAsStream(resource)) {
            return Objects.requireNonNull(stream, resource).readAllBytes();
        }
    }
}
