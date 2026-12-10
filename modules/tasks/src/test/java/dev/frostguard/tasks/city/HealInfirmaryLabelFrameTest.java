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
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

class HealInfirmaryLabelFrameTest {

    // Same caption area HealTroopsRoutine reads for the alternate Heal button position.
    private static final PointData LABEL_TOP_LEFT = new PointData(377, 918);
    private static final PointData LABEL_BOTTOM_RIGHT = new PointData(456, 957);

    @Test
    void readsHealCaptionOnInfirmaryPanelFrame() throws IOException, OcrException {
        String text = OcrEngine.recognizeText(
                rgbaFrame(image("/city/heal-infirmary-panel-20261209.png")),
                LABEL_TOP_LEFT,
                LABEL_BOTTOM_RIGHT,
                CommonOCRSettings.BUTTON_LABEL_SETTINGS);

        assertTrue(text.toLowerCase().contains("heal"), () -> "Heal caption missed: '" + text + "'");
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
