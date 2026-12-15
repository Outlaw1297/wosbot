package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import java.awt.Color;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Running-queue frame from 2026-12-13: white HH:MM:SS sits near y=1098 above Finish.
 */
class JourneyOfLightQueueTimerFrameTest {

    private static final OcrSettingsData ISOLATED = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .isolateForeground(true)
            .targetColor(Color.WHITE)
            .build();
    private static final OcrSettingsData PLAIN = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .build();

    @Test
    void readsDurationTimersFromRunningQueueSlots() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/events/journey-of-light-queues-running-20261213.png"));
        int readable = 0;
        StringBuilder detail = new StringBuilder();
        for (JourneyOfLightLayout.QueueSlot slot : JourneyOfLightLayout.queueSlots()) {
            String isolated = OcrEngine.recognizeText(
                    frame, slot.timerBand().topLeft(), slot.timerBand().bottomRight(), ISOLATED);
            String plain = OcrEngine.recognizeText(
                    frame, slot.timerBand().topLeft(), slot.timerBand().bottomRight(), PLAIN);
            detail.append(" slot").append(slot.number())
                    .append(" isolated='").append(isolated)
                    .append("' plain='").append(plain).append("'");
            if (GameTimeUtils.isAcceptedFormat(isolated) || GameTimeUtils.isAcceptedFormat(plain)) {
                readable++;
            }
        }
        assertTrue(readable >= 3, "expected most running queue timers to OCR; readable="
                + readable + detail);
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = JourneyOfLightQueueTimerFrameTest.class.getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing fixture " + resource));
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
