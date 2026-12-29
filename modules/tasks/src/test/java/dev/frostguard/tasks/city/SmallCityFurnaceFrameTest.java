package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.time.Duration;
import java.util.Objects;
import java.util.function.BiFunction;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.engine.helper.SidebarHandle;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/** Frames of furnace 5 to 7 cities from 26 Dec 2026. */
class SmallCityFurnaceFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"small-city/home-building-selected.png", "small-city/home-guide-hand.png"})
    void aSmallCityHasNoSidebarHandle(String frame) throws IOException {
        assertFalse(SidebarHandle.isVisible(new Frame(frame).image));
    }

    @ParameterizedTest
    @ValueSource(strings = {"city-home-bonus-entry-20261207.png", "heal-infirmary-busy-radial-20261217.png",
            "heal-infirmary-busy-long-countdown-20261217.png", "heal-research-center-busy-radial-20261217.png"})
    void aDevelopedCityKeepsItsSidebarHandle(String frame) throws IOException {
        assertTrue(SidebarHandle.isVisible(new Frame(frame).image));
    }

    @ParameterizedTest
    @ValueSource(strings = {"small-city/furnace-panel.png", "small-city/furnace-panel-guide-hand.png"})
    void findsTheFurnacePanelByTitleAndBlueHeaderButton(String name) throws IOException {
        Frame frame = new Frame(name);
        assertTrue(SmallCityUpgradePage.isFurnacePanel(frame.matcher(), frame.image));
        assertNull(SmallCityUpgradePage.read(frame.matcher(), frame.image));
    }

    @ParameterizedTest
    @ValueSource(strings = {"small-city/requirements-building-and-resources.png", "small-city/requirements-met.png",
            "small-city/storm-asks-for-furnace.png", "small-city/building-requirements-met.png",
            "small-city/obtain-more-use-rows.png", "small-city/home-building-selected.png",
            "furnace-detail-upgrade-20260927.png", "furnace-detail-busy-upgrading-20261207.png"})
    void doesNotTakeOtherPagesForTheFurnacePanel(String name) throws IOException {
        Frame frame = new Frame(name);
        assertFalse(SmallCityUpgradePage.isFurnacePanel(frame.matcher(), frame.image));
    }

    @Test
    void readsAMissingBuildingAndAGreyUpgrade() throws IOException {
        SmallCityUpgradePage page = new Frame("small-city/requirements-building-and-resources.png").page();
        assertNear(new PointData(615, 967), page.go());
        assertNear(new PointData(613, 1038), page.obtain());
        assertFalse(page.enabled());
    }

    @Test
    void readsMetRequirementsAndTheirDurations() throws IOException {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        assertReady("small-city/requirements-met.png", new PointData(538, 1196), Duration.ofHours(1));
        assertReady("small-city/building-requirements-met.png", new PointData(530, 1029), Duration.ofSeconds(8));
    }

    @ParameterizedTest
    @ValueSource(strings = {"small-city/obtain-more-use-rows.png", "small-city/storm-asks-for-furnace.png",
            "small-city/home-building-selected.png", "small-city/home-guide-hand.png",
            // The guide hand covers the label here; the visit polls until it moves away.
            "small-city/requirements-resources.png"})
    void readsNoRequirementsFromOtherOrCoveredPages(String name) throws IOException {
        assertNull(new Frame(name).page());
    }

    @Test
    void theStormBannerAndItsFurnaceRowAreRead() throws IOException {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        assertTrue(SmallCityStormPage.bannerVisible(new Frame("small-city/home-building-selected.png").ocr()));
        assertTrue(SmallCityStormPage.bannerVisible(new Frame("small-city/home-guide-hand.png").ocr()));
        assertFalse(SmallCityStormPage.bannerVisible(new Frame("city-home-bonus-entry-20261207.png").ocr()));

        Frame storm = new Frame("small-city/storm-asks-for-furnace.png");
        assertNear(new PointData(578, 1048), SmallCityStormPage.furnaceGo(storm.matcher(), storm.ocr()));
    }

    @Test
    void aStormWithoutAFurnaceGoalOffersNoShortcut() throws IOException {
        assumeTrue(System.getProperty("os.name").startsWith("Windows"));
        Frame storm = new Frame("small-city/storm-asks-for-furnace.png");
        // Keep only the coal row by copying it over the furnace row.
        BufferedImage coal = storm.image.getSubimage(40, 1125, 640, 105);
        BufferedImage copy = new BufferedImage(640, 105, BufferedImage.TYPE_3BYTE_BGR);
        copy.getGraphics().drawImage(coal, 0, 0, null);
        storm.image.getGraphics().drawImage(copy, 40, 992, null);
        Frame edited = new Frame(storm.image);
        assertNull(SmallCityStormPage.furnaceGo(edited.matcher(), edited.ocr()));
    }

    /** The guide hand covers the Upgrade hex on the second frame. */
    @ParameterizedTest
    @ValueSource(strings = {"small-city/home-building-selected.png", "small-city/home-guide-hand.png"})
    void theRequiredBuildingOffersItsUpgradeAction(String name) throws IOException {
        Frame frame = new Frame(name);
        CityUpgradeAction.Decision action = CityUpgradeAction.inspect(frame.matcher(), frame.image);
        assertFalse(action.busy());
        assertNotNull(action.upgrade(), action.evidence());
        assertTrue(Math.abs(action.upgrade().getX() - 360) <= 25, action.upgrade().toString());
        assertTrue(Math.abs(action.upgrade().getY() - 870) <= 30, action.upgrade().toString());
    }

    private static void assertReady(String name, PointData upgrade, Duration duration) throws IOException {
        Frame frame = new Frame(name);
        SmallCityUpgradePage page = frame.page();
        assertNull(page.go());
        assertNull(page.obtain());
        assertTrue(page.enabled());
        assertNear(upgrade, page.upgrade());
        assertEquals(duration, SmallCityFurnaceVisit.readDuration(page, frame.ocr()));
    }

    private static void assertNear(PointData expected, PointData actual) {
        assertNotNull(actual);
        assertTrue(Math.abs(expected.getX() - actual.getX()) <= 6 && Math.abs(expected.getY() - actual.getY()) <= 6,
                "expected " + expected + " but was " + actual);
    }

    private static final class Frame {
        private final byte[] png;
        private final BufferedImage image;

        private Frame(String name) throws IOException {
            try (var input = Objects.requireNonNull(getClass().getResourceAsStream("/city/" + name), name)) {
                png = input.readAllBytes();
            }
            image = ImageIO.read(new ByteArrayInputStream(png));
        }

        private Frame(BufferedImage edited) throws IOException {
            var out = new java.io.ByteArrayOutputStream();
            ImageIO.write(edited, "png", out);
            png = out.toByteArray();
            image = edited;
        }

        private FurnacePanelDetector.Matcher matcher() {
            return (template, area, threshold) -> OpenCvPatternLocator.locatePattern(
                    png, template, area.topLeft(), area.bottomRight(), threshold);
        }

        private SmallCityUpgradePage page() {
            return SmallCityUpgradePage.read(matcher(), image);
        }

        private BiFunction<AreaData, OcrSettingsData, String> ocr() {
            byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
            int offset = 0;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int rgb = image.getRGB(x, y);
                    rgba[offset++] = (byte) (rgb >> 16);
                    rgba[offset++] = (byte) (rgb >> 8);
                    rgba[offset++] = (byte) rgb;
                    rgba[offset++] = (byte) 0xFF;
                }
            }
            RawImageData raw = RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
            return (area, preset) -> {
                try {
                    return OcrEngine.recognizeText(raw, area.topLeft(), area.bottomRight(), preset).trim();
                } catch (OcrException e) {
                    throw new AssertionError(e);
                }
            };
        }
    }
}
