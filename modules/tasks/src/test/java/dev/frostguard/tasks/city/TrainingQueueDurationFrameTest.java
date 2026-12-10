package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

class TrainingQueueDurationFrameTest {

    @Test
    void readsTrainingTimersWithWhiteDurationPreset() throws IOException, OcrException {
        RawImageData frame = rgbaFrame(image("/city/training-sidebar-timers-20261209.png"));

        String topTimer = OcrEngine.recognizeText(
                frame, new PointData(161, 515), new PointData(289, 550), LeftMenuTextSettings.WHITE_DURATION);
        String bottomTimer = OcrEngine.recognizeText(
                frame, new PointData(161, 815), new PointData(289, 850), LeftMenuTextSettings.WHITE_DURATION);

        assertTrue(GameTimeUtils.isAcceptedFormat(topTimer), () -> "Top timer not accepted: '" + topTimer + "'");
        assertTrue(GameTimeUtils.isAcceptedFormat(bottomTimer), () -> "Bottom timer not accepted: '" + bottomTimer + "'");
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
