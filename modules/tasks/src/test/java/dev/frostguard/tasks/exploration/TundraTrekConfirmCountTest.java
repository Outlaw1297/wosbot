package dev.frostguard.tasks.exploration;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TundraTrekConfirmCountTest {

    @Test
    void keepsTheLastPlausibleCountAndIgnoresIconText() {
        assertNull(TundraTrekAutoRoutine.parseConfirmCount("oe"));
        assertEquals(20, TundraTrekAutoRoutine.parseConfirmCount("20"));
        assertEquals(20, TundraTrekAutoRoutine.parseConfirmCount("oe 20"));
    }

    @Test
    void successfulTrekWaitsFourHours() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 16, 18, 0);
        assertEquals(now.plusHours(4), TundraTrekAutoRoutine.nextCheckAfterSuccessfulTrek(now));
    }

    @Test
    void readsTwentyFromTheIdleButtonDigits() throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(getClass()
                .getResourceAsStream("/tundra/idle-confirm-digits.png")));
        RawImageData frame = rgbaFrame(image);
        AreaData crop = AreaData.of(0, 0, image.getWidth() - 1, image.getHeight() - 1);

        String text = OcrEngine.recognizeText(
                frame, crop.topLeft(), crop.bottomRight(), TundraTrekAutoRoutine.confirmDigitSettings());

        assertEquals(20, TundraTrekAutoRoutine.parseConfirmCount(text));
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
