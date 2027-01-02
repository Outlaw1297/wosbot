package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;

class TaskListPanelTest {

    @Test
    void recognizesTheTaskListTitle() {
        assertTrue(TaskListPanel.isOpen("Task List"));
        assertTrue(TaskListPanel.isOpen("TaskList"));
        assertFalse(TaskListPanel.isOpen("Survivor Status"));
        assertFalse(TaskListPanel.isOpen(""));
    }

    @Test
    void readsTheTaskListTitleOnTheSavedFrame() throws Exception {
        String title = OcrEngine.recognizeText(frame("task-list-title-20261231"),
                CommonGameAreas.TASK_LIST_TITLE.topLeft(),
                CommonGameAreas.TASK_LIST_TITLE.bottomRight(),
                CommonOCRSettings.WHITE_PANEL_TITLE_SETTINGS);
        assertTrue(TaskListPanel.isOpen(title), "OCR='" + title + "'");
    }

    @Test
    void closesTheListWithOneTap() {
        int[] taps = {0};

        assertTrue(TaskListPanel.close("test", () -> false, () -> taps[0]++, ms -> { }));
        assertEquals(1, taps[0]);
    }

    @Test
    void stopsAfterTheBoundedCloseAttempts() {
        int[] taps = {0};

        assertFalse(TaskListPanel.close("test", () -> true, () -> taps[0]++, ms -> { }));
        assertEquals(TaskListPanel.MAX_CLOSE_ATTEMPTS, taps[0]);
    }

    private static RawImageData frame(String name) throws IOException {
        BufferedImage image;
        try (InputStream stream = TaskListPanelTest.class.getResourceAsStream("/navigation/" + name + ".png")) {
            image = ImageIO.read(Objects.requireNonNull(stream, name));
        }
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
