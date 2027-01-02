package dev.frostguard.tasks.combat;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ArenaRoutineServerFrameTest {

    private static final int OPPONENT_SPACING = 128;
    private static final String[] EXPECTED_SERVERS = {"1163", "1160", "1161", "1158", "1161"};

    @Test
    void readsFourDigitServersFromTheSharedOpponentRowOrigin() throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(getClass()
                .getResourceAsStream("/arena/challenge-list-server-rows-20261230.png")));
        RawImageData frame = rgbaFrame(image);

        assertEquals(376, ArenaRoutine.opponentBaseY());
        for (int opponent = 1; opponent <= EXPECTED_SERVERS.length; opponent++) {
            int opponentY = ArenaRoutine.opponentBaseY() + ((opponent - 1) * OPPONENT_SPACING);
            AreaData area = ArenaRoutine.serverTextArea(opponentY);
            String text = OcrEngine.recognizeText(
                    frame, area.topLeft(), area.bottomRight(), ArenaRoutine.serverOcrSettings());
            assertEquals(
                    EXPECTED_SERVERS[opponent - 1],
                    ArenaRoutine.parseArenaServer(text, "1160"),
                    () -> "Opponent server OCR was '" + text + "'");
            AreaData retryArea = ArenaRoutine.serverRetryTextArea(opponentY);
            String retryText = OcrEngine.recognizeText(
                    frame, retryArea.topLeft(), retryArea.bottomRight(), ArenaRoutine.serverRetryOcrSettings());
            String retryParsed = ArenaRoutine.parseArenaServer(retryText, "1160");
            if (retryParsed != null) {
                assertEquals(EXPECTED_SERVERS[opponent - 1], retryParsed,
                        () -> "Opponent server retry OCR was '" + retryText + "'");
            }
        }
    }

    @Test
    void retryCropKeepsAFullyVisibleFourDigitServer() throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(getClass()
                .getResourceAsStream("/arena/challenge-list-cross-server-20261231.png")));
        RawImageData frame = rgbaFrame(image);
        String[] expected = {"4574", "4576", "4576", "4574", "4574"};

        for (int opponent = 1; opponent <= expected.length; opponent++) {
            int opponentY = ArenaRoutine.opponentBaseY() + ((opponent - 1) * OPPONENT_SPACING);
            AreaData area = ArenaRoutine.serverTextArea(opponentY);
            String text = OcrEngine.recognizeText(
                    frame, area.topLeft(), area.bottomRight(), ArenaRoutine.serverOcrSettings());
            String parsed = ArenaRoutine.parseArenaServer(text, "4576");
            if (parsed == null) {
                AreaData retryArea = ArenaRoutine.serverRetryTextArea(opponentY);
                text = OcrEngine.recognizeText(
                        frame, retryArea.topLeft(), retryArea.bottomRight(), ArenaRoutine.serverRetryOcrSettings());
                parsed = ArenaRoutine.parseArenaServer(text, "4576");
            }
            int opponentNumber = opponent;
            String accepted = parsed;
            String observed = text;
            assertEquals(expected[opponentNumber - 1], accepted,
                    () -> "Opponent " + opponentNumber + " server OCR was '" + observed + "'");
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
