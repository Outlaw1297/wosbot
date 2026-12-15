package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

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

        assertTrue(inWideStrip.isFound(),
                "wide-strip header miss; legacyScore=" + inLegacy.getMatchScore()
                        + " wideScore=" + inWideStrip.getMatchScore());
        assertTrue(inWideStrip.getPoint().getY() < CommonGameAreas.MARCH_PANEL_HEADER_AREA.topLeft().getY(),
                "expected Marching header above legacy y=300, got y=" + inWideStrip.getPoint().getY());
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = IntelMarchHeaderFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }
}
