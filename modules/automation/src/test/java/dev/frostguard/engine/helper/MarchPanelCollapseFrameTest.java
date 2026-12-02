package dev.frostguard.engine.helper;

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

class MarchPanelCollapseFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded the native library in this JVM.
        }
    }

    @Test
    void detectsExpandedMarchingHeaderAndCollapseCaret() throws IOException {
        byte[] frame = resource("world-march-expanded-redacted-20261104.png");
        assertTrue(OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_HEADER,
                CommonGameAreas.MARCH_PANEL_HEADER_AREA.topLeft(),
                CommonGameAreas.MARCH_PANEL_HEADER_AREA.bottomRight(),
                88).isFound());
        assertTrue(OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_COLLAPSE_CARET,
                CommonGameAreas.MARCH_PANEL_COLLAPSE_AREA.topLeft(),
                CommonGameAreas.MARCH_PANEL_COLLAPSE_AREA.bottomRight(),
                88).isFound());
    }

    @Test
    void detectsTheHigherCurrentCaretOutsideTheOriginalHeaderBox() throws IOException {
        byte[] frame = resource("march-panel-high-20261109.png");
        ImageSearchResultData current = OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_COLLAPSE_CARET_CURRENT,
                new PointData(0, 0),
                new PointData(260, 120),
                88);
        assertTrue(current.isFound(), () -> "Current caret missed: " + current);
        assertTrue(Math.abs(current.getPoint().getX() - 19) <= 4, () -> "x=" + current.getPoint());
        assertTrue(Math.abs(current.getPoint().getY() - 68) <= 6, () -> "y=" + current.getPoint());
        assertTrue(!OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.MARCHES_AREA_COLLAPSE_CARET,
                new PointData(0, 0),
                new PointData(260, 120),
                88).isFound());
    }

    private byte[] resource(String name) throws IOException {
        try (InputStream stream = getClass().getResourceAsStream("/navigation/" + name)) {
            return Objects.requireNonNull(stream, "Missing test fixture: " + name).readAllBytes();
        }
    }
}
