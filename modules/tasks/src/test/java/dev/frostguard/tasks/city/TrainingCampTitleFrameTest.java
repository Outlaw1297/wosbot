package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.OcrEngine;

class TrainingCampTitleFrameTest {

    private static final PointData TITLE_TOP_LEFT = new PointData(180, 20);
    private static final PointData TITLE_BOTTOM_RIGHT = new PointData(540, 70);

    @Test
    void infantryTitleAfterAMissedMarksmanTabIsNotMarksman() throws Exception {
        String title = readTitle("/training/camp-title-infantry-while-marksman-20261231.png");

        assertTrue(TrainingRoutine.campTitleIndicates("INFANTRY", title),
                () -> "Infantry title OCR was '" + title + "'");
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", title),
                () -> "Missed Marksman tab still read as Marksman: '" + title + "'");
    }

    @Test
    void marksmanTitleMatchesTheRequestedCamp() throws Exception {
        String title = readTitle("/training/marksman-t6-promotable-20260727.png");

        assertTrue(TrainingRoutine.campTitleIndicates("MARKSMAN", title),
                () -> "Marksman title OCR was '" + title + "'");
    }

    @Test
    void lancerTitleAfterAMissedMarksmanTabIsNotMarksman() throws Exception {
        String title = readTitle("/training/camp-title-lancer-while-marksman-20261231.png");

        assertTrue(TrainingRoutine.campTitleIndicates("LANCER", title),
                () -> "Lancer title OCR was '" + title + "'");
        assertFalse(TrainingRoutine.campTitleIndicates("MARKSMAN", title),
                () -> "Missed Marksman tab still read as Marksman: '" + title + "'");
    }

    private static String readTitle(String resource) throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(
                TrainingCampTitleFrameTest.class.getResourceAsStream(resource)));
        return OcrEngine.recognizeText(
                rgbaFrame(image),
                TITLE_TOP_LEFT,
                TITLE_BOTTOM_RIGHT,
                CommonOCRSettings.SURVIVOR_STATUS_BUILDING_NAME_SETTINGS);
    }

    private static RawImageData rgbaFrame(BufferedImage image) throws IOException {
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
