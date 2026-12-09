package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class ReplenishAllButtonFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void woodhouseObtainMoreShowsDisabledReplenishAll() throws IOException {
        BufferedImage frame = load("/city/obtain-more-replenish-disabled-20261207.png");

        assertEquals(ReplenishAllButton.State.DISABLED, ReplenishAllButton.classify(frame));

        byte[] bytes = resourceBytes("/city/obtain-more-replenish-disabled-20261207.png");
        ImageSearchResultData blueTemplate = OpenCvPatternLocator.locatePattern(
                bytes,
                "/templates/home/camp/replenishall.png",
                ReplenishAllButton.TOP_LEFT,
                ReplenishAllButton.BOTTOM_RIGHT,
                0);
        assertTrue(blueTemplate.getMatchScore() < 90,
                "Blue Replenish All template must not match the grey footer: "
                        + blueTemplate.getMatchScore());
    }

    @Test
    void enabledObtainMoreKeepsBlueReplenishAll() throws IOException {
        BufferedImage frame = load("/city/obtain-more-replenish-enabled-20260717.png");
        assertEquals(ReplenishAllButton.State.ENABLED, ReplenishAllButton.classify(frame));
    }

    @Test
    void classifyCountsPreferBlueOverGreyBody() {
        assertEquals(ReplenishAllButton.State.ENABLED,
                ReplenishAllButton.classifyCounts(1200, 2000));
        assertEquals(ReplenishAllButton.State.DISABLED,
                ReplenishAllButton.classifyCounts(0, 900));
        assertEquals(ReplenishAllButton.State.ABSENT,
                ReplenishAllButton.classifyCounts(10, 10));
    }

    private static BufferedImage load(String path) throws IOException {
        try (InputStream in = ReplenishAllButtonFrameTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(in, path));
        }
    }

    private static byte[] resourceBytes(String path) throws IOException {
        try (InputStream in = ReplenishAllButtonFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(in, path).readAllBytes();
        }
    }
}
