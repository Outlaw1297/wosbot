package dev.frostguard.tasks.alliance;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;

import javax.imageio.ImageIO;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Saved frames of 2026-12-29. Everything outside the areas under test is blanked out. Coordinates of scouted cities
 * and of the scouting account were replaced with the same digit shapes in another order, or with another map frame.
 */
final class ScoutFrames {

    private ScoutFrames() {
    }

    static BufferedImage image(String name) {
        try (InputStream stream = ScoutFrames.class.getResourceAsStream("/alliance/scouting/" + name + ".png")) {
            return ImageIO.read(stream);
        } catch (IOException exception) {
            throw new UncheckedIOException(exception);
        }
    }

    static RawImageData frame(String name) {
        return frame(image(name));
    }

    static RawImageData frame(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int index = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[index++] = (byte) (rgb >> 16);
                rgba[index++] = (byte) (rgb >> 8);
                rgba[index++] = (byte) rgb;
                rgba[index++] = (byte) 255;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }

    static String text(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            return OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
        } catch (OcrException exception) {
            throw new IllegalStateException(exception);
        }
    }
}
