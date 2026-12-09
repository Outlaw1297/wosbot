package dev.frostguard.tasks.dailies;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.tasks.lifecycle.TrekExitHintClassifier;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertTrue;

class IntelRewardsOverlayFrameTest {

    @Test
    void recognizesTapAnywhereExitOnIntelRewardsOverlay() throws IOException, OcrException {
        BufferedImage fixture = image("/intel/intel-rewards-overlay-20261207.png");
        String ocr = OcrEngine.recognizeText(
                rawRgbaFrame(fixture),
                CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.topLeft(),
                CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.bottomRight(),
                CommonOCRSettings.STARTUP_EXIT_HINT_SETTINGS);
        TrekExitHintClassifier.Evidence evidence = TrekExitHintClassifier.inspect(ocr);
        assertTrue(evidence.detected(), () -> "OCR='" + ocr + "', normalized='"
                + evidence.normalizedText() + "'");
    }

    private static BufferedImage image(String path) throws IOException {
        try (InputStream stream = IntelRewardsOverlayFrameTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing fixture " + path));
        }
    }

    private static RawImageData rawRgbaFrame(BufferedImage frame) {
        byte[] pixels = new byte[frame.getWidth() * frame.getHeight() * 4];
        for (int y = 0, offset = 0; y < frame.getHeight(); y++) {
            for (int x = 0; x < frame.getWidth(); x++, offset += 4) {
                int argb = frame.getRGB(x, y);
                pixels[offset] = (byte) ((argb >> 16) & 0xFF);
                pixels[offset + 1] = (byte) ((argb >> 8) & 0xFF);
                pixels[offset + 2] = (byte) (argb & 0xFF);
                pixels[offset + 3] = (byte) 255;
            }
        }
        return RawImageData.capture(pixels, frame.getWidth(), frame.getHeight(), 32);
    }
}
