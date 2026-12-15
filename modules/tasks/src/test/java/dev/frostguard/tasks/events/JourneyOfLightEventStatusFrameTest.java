package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Dia 2026-12-13 live event-status: navigation reached Journey of Light, then
 * status OCR stayed UNKNOWN under SINGLE_LINE on the title and queue bands.
 */
class JourneyOfLightEventStatusFrameTest {

    private static final PointData STATUS_TOP_LEFT = new PointData(35, 275);
    private static final PointData STATUS_BOTTOM_RIGHT = new PointData(685, 405);
    private static final PointData QUEUES_TOP_LEFT = new PointData(40, 980);
    private static final PointData QUEUES_BOTTOM_RIGHT = new PointData(690, 1220);
    private static final PointData DISPATCH_TOP_LEFT = new PointData(40, 1140);
    private static final PointData DISPATCH_BOTTOM_RIGHT = new PointData(320, 1240);

    private static final OcrSettingsData EVENT_PANEL_SETTINGS = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SPARSE)
            .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
            .build();

    @Test
    void sparsePanelOcrClassifiesActiveEventOnDiaFrame() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/events/journey-of-light-active-event-status-20261213.png"));

        String status = OcrEngine.recognizeText(
                frame, STATUS_TOP_LEFT, STATUS_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);
        String queues = OcrEngine.recognizeText(
                frame, QUEUES_TOP_LEFT, QUEUES_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);
        String dispatch = OcrEngine.recognizeText(
                frame, DISPATCH_TOP_LEFT, DISPATCH_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);

        assertEquals(JourneyOfLightEventStatus.ACTIVE,
                JourneyOfLightEventStatus.classify(status, queues),
                () -> "status='" + status + "' queues='" + queues + "'");
        assertEquals(JourneyOfLightEventStatus.ACTIVE,
                JourneyOfLightEventStatus.classify(status, dispatch),
                () -> "status='" + status + "' dispatch='" + dispatch + "'");
    }

    @Test
    void singleLineButtonPresetMissesActiveControlsOnDiaFrame() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/events/journey-of-light-active-event-status-20261213.png"));

        String status = OcrEngine.recognizeText(
                frame, STATUS_TOP_LEFT, STATUS_BOTTOM_RIGHT, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        String queues = OcrEngine.recognizeText(
                frame, QUEUES_TOP_LEFT, QUEUES_BOTTOM_RIGHT, CommonOCRSettings.BUTTON_LABEL_SETTINGS);

        assertNotEquals(JourneyOfLightEventStatus.ACTIVE,
                JourneyOfLightEventStatus.classify(status, queues),
                () -> "unexpected ACTIVE from SINGLE_LINE status='" + status + "' queues='" + queues + "'");
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = JourneyOfLightEventStatusFrameTest.class.getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing test fixture: " + resource));
        }
    }

    private static RawImageData rgbaFrame(BufferedImage image) {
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
}
