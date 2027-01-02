package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class OverviewPanelTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void recognizesBothOverviewTabs() throws IOException {
        assertTrue(score("overview-schedule-20261227") >= OverviewPanel.THRESHOLD);
        assertTrue(score("overview-resources-20261227") >= OverviewPanel.THRESHOLD);
    }

    @Test
    void readsTheScheduleOverviewTitleOnTheSavedFrame() throws Exception {
        assertTrue(OverviewPanel.isOpen("Overview"));
        assertTrue(score("overview-schedule-20261231") >= OverviewPanel.THRESHOLD);
        String title = dev.frostguard.vision.ocr.OcrEngine.recognizeText(frame("overview-schedule-20261231"),
                CommonGameAreas.OVERVIEW_PANEL_TITLE_OCR.topLeft(),
                CommonGameAreas.OVERVIEW_PANEL_TITLE_OCR.bottomRight(),
                dev.frostguard.engine.nav.CommonOCRSettings.WHITE_PANEL_TITLE_SETTINGS);
        assertTrue(OverviewPanel.isOpen(title), "OCR='" + title + "'");
    }

    @Test
    void ignoresTheMapWithoutThePanel() throws IOException {
        assertTrue(score("march-panel-high-20261109") < OverviewPanel.THRESHOLD);
        assertTrue(score("world-march-expanded-redacted-20261104") < OverviewPanel.THRESHOLD);
    }

    @Test
    void closesThePanelWithOneTap() {
        int[] taps = {0};

        assertTrue(OverviewPanel.close("test", () -> false, () -> taps[0]++, ms -> { }));
        assertEquals(1, taps[0]);
    }

    @Test
    void stopsAfterTheBoundedCloseAttempts() {
        int[] taps = {0};

        assertFalse(OverviewPanel.close("test", () -> true, () -> taps[0]++, ms -> { }));
        assertEquals(OverviewPanel.MAX_CLOSE_ATTEMPTS, taps[0]);
    }

    private static double score(String name) throws IOException {
        AreaData area = CommonGameAreas.OVERVIEW_PANEL_TITLE;
        return OpenCvPatternLocator.locatePattern(frame(name), TemplatesEnum.GAME_HOME_OVERVIEW_TITLE.getTemplate(),
                area.topLeft(), area.bottomRight(), 0).getMatchPercentage();
    }

    private static RawImageData frame(String name) throws IOException {
        BufferedImage image;
        try (InputStream stream = OverviewPanelTest.class.getResourceAsStream("/navigation/" + name + ".png")) {
            image = ImageIO.read(Objects.requireNonNull(stream, name));
        }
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
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
