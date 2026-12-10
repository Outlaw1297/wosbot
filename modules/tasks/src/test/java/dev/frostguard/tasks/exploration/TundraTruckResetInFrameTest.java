package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDateTime;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

class TundraTruckResetInFrameTest {

    @Test
    void readsResetInTimerOnExhaustedDeparturesFrame() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/exploration/tundratruck-reset-in-20261209.png"));
        String text = OcrEngine.recognizeText(
                frame,
                TundraTruckEventRoutine.RESET_IN_OCR.topLeft(),
                TundraTruckEventRoutine.RESET_IN_OCR.bottomRight(),
                TundraTruckEventRoutine.RESET_IN_OCR_SETTINGS);

        LocalDateTime now = LocalDateTime.of(2026, 12, 9, 13, 54, 9);
        LocalDateTime resetAt = TundraTruckSchedule.parseResetIn(text, now);

        assertNotNull(resetAt, () -> "Reset-in timer not parsed from OCR: '" + text + "'");
        assertEquals(now.plusHours(3).plusMinutes(5).plusSeconds(51), resetAt);
    }

    private BufferedImage image(String resource) throws IOException {
        try (InputStream stream = getClass().getResourceAsStream(resource)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing test fixture: " + resource));
        }
    }

    private RawImageData rgbaFrame(BufferedImage image) {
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
