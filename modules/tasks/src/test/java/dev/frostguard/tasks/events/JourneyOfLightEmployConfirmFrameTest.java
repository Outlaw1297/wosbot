package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

class JourneyOfLightEmployConfirmFrameTest {

    private static final OcrSettingsData DIALOG_SETTINGS = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SPARSE)
            .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789,. ")
            .build();

    @Test
    void readsTwoThousandGemCostFromEmployConfirmDialog() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/events/journey-of-light-employ-confirm-2000-20261213.png"));
        String text = OcrEngine.recognizeText(
                frame,
                JourneyOfLightLayout.EMPLOY_CONFIRM_BODY.topLeft(),
                JourneyOfLightLayout.EMPLOY_CONFIRM_BODY.bottomRight(),
                DIALOG_SETTINGS);

        assertEquals(2000, JourneyOfLightLayout.parseEmployGemCost(text),
                () -> "dialog OCR='" + text + "'");
    }

    private static BufferedImage image(String resource) throws IOException {
        try (InputStream stream = JourneyOfLightEmployConfirmFrameTest.class.getResourceAsStream(resource)) {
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
