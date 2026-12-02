package dev.frostguard.tasks.combat;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArenaRoutineDailyChallengesFrameTest {

    @Test
    void readsFiveRemainingFromTheMeasuredDailyChallengesLine() throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(getClass()
                .getResourceAsStream("/arena/daily-challenges-remaining.png")));
        RawImageData frame = rgbaFrame(image);
        AreaData crop = AreaData.of(0, 0, image.getWidth() - 1, image.getHeight() - 1);

        String text = OcrEngine.recognizeText(
                frame, crop.topLeft(), crop.bottomRight(), ArenaRoutine.dailyChallengesOcrSettings());

        assertEquals(5, ArenaRoutine.parseDailyChallengesRemaining(text));
        assertEquals(214, ArenaRoutine.dailyChallengesRemainingArea().topLeft().col());
        assertEquals(940, ArenaRoutine.dailyChallengesRemainingArea().topLeft().row());
        assertEquals(438, ArenaRoutine.dailyChallengesRemainingArea().bottomRight().col());
        assertEquals(991, ArenaRoutine.dailyChallengesRemainingArea().bottomRight().row());
    }

    @Test
    void readsZeroBattlesDoneFromTheChestProgressLine() throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(getClass()
                .getResourceAsStream("/arena/daily-challenge-chest-progress.png")));
        RawImageData frame = rgbaFrame(image);
        AreaData crop = AreaData.of(0, 0, image.getWidth() - 1, image.getHeight() - 1);

        String text = OcrEngine.recognizeText(
                frame, crop.topLeft(), crop.bottomRight(), ArenaRoutine.dailyChestProgressOcrSettings());

        assertEquals(0, ArenaRoutine.parseDailyChestProgress(text));
        assertEquals(55, ArenaRoutine.dailyChestProgressArea().topLeft().col());
        assertEquals(1060, ArenaRoutine.dailyChestProgressArea().topLeft().row());
        assertEquals(185, ArenaRoutine.dailyChestProgressArea().bottomRight().col());
        assertEquals(1105, ArenaRoutine.dailyChestProgressArea().bottomRight().row());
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
