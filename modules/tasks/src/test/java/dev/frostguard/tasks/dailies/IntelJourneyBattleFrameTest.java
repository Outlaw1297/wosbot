package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;

class IntelJourneyBattleFrameTest {

    @Test
    void recognizesAJourneyBattleThatIsStillRunning() throws Exception {
        String text = read("/intel/journey-battle-running-20261228.png");

        assertTrue(IntelJourneyBattle.isRunning(text), () -> "Auto control missed: '" + text + "'");
    }

    @Test
    void doesNotTreatOtherScreensAsARunningBattle() throws Exception {
        assertFalse(IntelJourneyBattle.isRunning(read("/intel/deploy-missing-attack-still-open-20261229.png")));
        assertFalse(IntelJourneyBattle.isRunning(null));
        assertFalse(IntelJourneyBattle.isRunning("Auto Hunting"));
    }

    private static String read(String resource) throws Exception {
        BufferedImage image;
        try (InputStream stream = IntelJourneyBattleFrameTest.class.getResourceAsStream(resource)) {
            image = ImageIO.read(Objects.requireNonNull(stream, resource));
        }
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
        RawImageData frame = RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
        return OcrEngine.recognizeText(frame, IntelJourneyBattle.AUTO_AREA.topLeft(),
                IntelJourneyBattle.AUTO_AREA.bottomRight(), IntelJourneyBattle.AUTO_TEXT);
    }
}
