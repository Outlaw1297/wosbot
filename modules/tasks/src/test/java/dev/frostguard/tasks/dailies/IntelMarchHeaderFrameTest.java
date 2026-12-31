package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * The march-panel fixtures are live Deploy misses after Attack, reduced to the panel.
 * Before the header band, every such miss logged marchHeaderOcr='' and retried in
 * five minutes, because neither the header nor the caret template matches the
 * translucent panel.
 */
class IntelMarchHeaderFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void locatesMarchingHeaderAboveLegacyPanelBoxOnFullQueueWilderness() throws IOException {
        byte[] frame = bytes("/intel/deploy-missing-marching-full-20261214.png");

        ImageSearchResultData inLegacy = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_HEADER,
                CommonGameAreas.MARCH_PANEL_HEADER_AREA.topLeft(),
                CommonGameAreas.MARCH_PANEL_HEADER_AREA.bottomRight(),
                85);
        ImageSearchResultData inWideStrip = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_HEADER,
                new PointData(0, 160),
                new PointData(320, 400),
                85);

        assertTrue(inWideStrip.getMatchScore() >= inLegacy.getMatchScore(),
                "wide strip should score at least as well as the legacy y=300 band; legacyScore="
                        + inLegacy.getMatchScore() + " wideScore=" + inWideStrip.getMatchScore());

        // This fixture's header art is below the production 85% threshold (~32%), but the
        // best match still sits above the old panel box. Production OCR falls back on miss.
        ImageSearchResultData located = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_HEADER,
                new PointData(0, 160),
                new PointData(320, 400),
                25);
        assertTrue(located.isFound() && located.getPoint() != null,
                "even a loose match should find Marching in the left strip; score="
                        + located.getMatchScore());
        assertTrue(located.getPoint().getY() < CommonGameAreas.MARCH_PANEL_HEADER_AREA.topLeft().getY(),
                "expected Marching header above legacy y=300, got y=" + located.getPoint().getY());
    }

    @Test
    void headerBandReadsTheMarchingCountOnLiveDeployMisses() throws IOException, OcrException {
        assertMarching("/intel/march-panel-full-6of6-20261216.png", "6/6", true);
        assertMarching("/intel/march-panel-full-2of2-20261216.png", "2/2", true);
        assertMarching("/intel/deploy-missing-marching-full-20261214.png", "6/6", true);
        // A free slot is not a saturated queue; the caller decides whether to retry.
        assertMarching("/intel/march-panel-free-slot-5of6-20261215.png", "5/6", false);
    }

    /** Tesseract builds differ in stray glyphs around the header, so compare the parsed count. */
    private static void assertMarching(String path, String count, boolean full) throws IOException, OcrException {
        String text = headerBand(path);
        assertTrue(IntelligenceRoutine.isMarchingHeader(text), () -> path + " read '" + text + "'");
        assertTrue(text.replace(" ", "").contains("Marching" + count), () -> path + " read '" + text + "'");
        assertEquals(full, IntelligenceRoutine.isSaturatedMarchHeader(text), () -> path + " read '" + text + "'");
    }

    @Test
    void findsAttackStillOpenAfterADeployMiss() throws IOException {
        byte[] frame = bytes("/intel/deploy-missing-attack-still-open-20261229.png");

        ImageSearchResultData attack = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.INTEL_ATTACK, new PointData(0, 0), new PointData(720, 1280), 90);
        ImageSearchResultData deploy = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.DEPLOY_BUTTON, new PointData(0, 0), new PointData(720, 1280), 90);

        assertTrue(attack.isFound(), () -> "Attack score=" + attack.getMatchScore());
        assertFalse(deploy.isFound());
    }

    @Test
    void headerBandOnTheIntelScreenIsNotAMarchingHeader() throws IOException, OcrException {
        assertFalse(IntelligenceRoutine.isMarchingHeader(headerBand("/intel/intel-claim-all-live.png")));
        assertFalse(IntelligenceRoutine.isMarchingHeader(headerBand("/intel/intel-dual-buttons-20261104.png")));
    }

    private static String headerBand(String path) throws IOException, OcrException {
        AreaData band = CommonGameAreas.MARCH_PANEL_COUNT_ROW;
        return OcrEngine.recognizeText(rgbaFrame(bytes(path)), band.topLeft(), band.bottomRight(),
                CommonOCRSettings.MARCH_PANEL_HEADER_SETTINGS).trim();
    }

    private static RawImageData rgbaFrame(byte[] png) throws IOException {
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = IntelMarchHeaderFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }
}
