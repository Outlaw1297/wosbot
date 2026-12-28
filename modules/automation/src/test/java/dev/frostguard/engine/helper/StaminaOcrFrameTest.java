package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;

class StaminaOcrFrameTest {

    @Test
    void obtainMoreDialogReadsCurrentStaminaFractionAndNumerator() throws Exception {
        String text = OcrEngine.recognizeText(
                rgbaFrame(image("/stamina/obtain-more-130-of-200.png")),
                CommonGameAreas.STAMINA_OCR_AREA.topLeft(),
                CommonGameAreas.STAMINA_OCR_AREA.bottomRight(),
                CommonOCRSettings.HUD_STAMINA_FRACTION_SETTINGS).trim();

        assertEquals("130/200", text);
        assertEquals(130, StaminaHelper.parseHudStamina(text));
    }

    @Test
    void splitReadRecoversOverCapFractionsWhereSevenReadsAsSlash() throws Exception {
        assertEquals(2765, readWithFallback("/stamina/obtain-more-2765-of-200-20261226.png"));
        assertEquals(2271, readWithFallback("/stamina/obtain-more-2271-of-200-20261222.png"));
        assertEquals(2747, readWithFallback("/stamina/obtain-more-2747-of-200-20261219.png"));
        assertEquals(5702, readWithFallback("/stamina/obtain-more-5702-of-200-20261215.png"));
    }

    @Test
    void splitReadRejectsWelcomeBackAndMalformedNumerators() throws Exception {
        assertNull(readWithFallback("/stamina/welcome-back-over-hud-20261227.png"));
        assertNull(StaminaFractionSplit.parseNumerator(""));
        assertNull(StaminaFractionSplit.parseNumerator("2,27"));
        assertNull(StaminaFractionSplit.parseNumerator("2147483648"));
    }

    @Test
    void recognizesWelcomeBackThatLooksLikeTheStaminaDialog() throws Exception {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
        BufferedImage welcomeBack = image("/stamina/welcome-back-over-hud-20261227.png");
        assertTrue(StaminaDialogPresence.looksOpen(welcomeBack));

        WelcomeBackDialog.Evidence evidence = WelcomeBackDialog.inspect(rgbaFrame(welcomeBack));
        assertTrue(evidence.detected());
        assertTrue(evidence.confirm().hasMatchedArea());
        assertFalse(WelcomeBackDialog.inspect(rgbaFrame(image("/stamina/obtain-more-130-of-200.png"))).detected());
    }

    private Integer readWithFallback(String resource) throws Exception {
        RawImageData frame = rgbaFrame(image(resource));
        String text = OcrEngine.recognizeText(frame,
                CommonGameAreas.STAMINA_OCR_AREA.topLeft(),
                CommonGameAreas.STAMINA_OCR_AREA.bottomRight(),
                CommonOCRSettings.HUD_STAMINA_FRACTION_SETTINGS);
        Integer value = StaminaHelper.parseHudStamina(StaminaHelper.withSplitFallback(text, frame));
        assertEquals(value, StaminaFractionSplit.read(frame), resource);
        return value;
    }

    @Test
    void recoversGroupedStaminaAndRejectsAmbiguousFractions() {
        assertEquals(3723, StaminaHelper.parseHudStamina("3/723/200"));
        assertEquals(3723, StaminaHelper.parseHudStamina("3,723 / 200"));
        assertEquals(3723, StaminaHelper.parseHudStamina("3723/200"));
        assertEquals(3, StaminaHelper.parseHudStamina("3/200"));
        assertEquals(0, StaminaHelper.parseHudStamina("0/200"));
        assertNull(StaminaHelper.parseHudStamina("97/53/200"));
        assertNull(StaminaHelper.parseHudStamina("3/723/20"));
        assertNull(StaminaHelper.parseHudStamina("3/200/200/20"));
        assertNull(StaminaHelper.parseHudStamina("2147483648/200"));
    }

    private BufferedImage image(String resource) throws Exception {
        return ImageIO.read(Objects.requireNonNull(getClass().getResourceAsStream(resource)));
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
