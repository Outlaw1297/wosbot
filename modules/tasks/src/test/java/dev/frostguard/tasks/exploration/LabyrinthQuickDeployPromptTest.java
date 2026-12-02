package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class LabyrinthQuickDeployPromptTest {

    @Test
    void findsTheEmptyWeeklyCheckbox() throws IOException {
        PointData checkbox = LabyrinthQuickDeployPrompt.locateCheckbox(
                frame("/exploration/labyrinth-quick-deploy-prompt-20261109.png"));

        assertTrue(checkbox.getX() >= 170 && checkbox.getX() <= 220, checkbox.toString());
        assertTrue(checkbox.getY() >= 690 && checkbox.getY() <= 740, checkbox.toString());
    }

    @Test
    void findsASyntheticEmptyCheckbox() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 173, 696, 208, 731, 0x94B2C4);

        PointData checkbox = LabyrinthQuickDeployPrompt.locateCheckbox(frame);

        assertTrue(checkbox.getX() >= 170 && checkbox.getX() <= 220, checkbox.toString());
        assertTrue(checkbox.getY() >= 690 && checkbox.getY() <= 740, checkbox.toString());
    }

    @Test
    void ignoresAFrameWithoutThePrompt() {
        assertNull(LabyrinthQuickDeployPrompt.locateCheckbox(
                new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB)));
    }

    private static void fill(BufferedImage frame, int x0, int y0, int x1, int y1, int rgb) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                frame.setRGB(x, y, rgb);
            }
        }
    }

    private static BufferedImage frame(String path) throws IOException {
        try (InputStream stream = LabyrinthQuickDeployPromptTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, path));
        }
    }
}
