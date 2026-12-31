package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class StaminaDialogPresenceTest {

    @BeforeAll
    static void loadOpenCv() throws Exception {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void cityWithoutTheStaminaDialogIsAnUncoveredMap() throws Exception {
        BufferedImage frame = image("/stamina/city-without-stamina-dialog-20261229.png");
        assertFalse(StaminaDialogPresence.looksOpen(frame));
        assertTrue(StaminaDialogPresence.onUncoveredMap(raw(frame)));
        assertTrue(StaminaDialogPresence.onUncoveredMap(
                raw(image("/intel/live-20260819/daily-sidebar-gain.png"))));
    }

    @Test
    void dialogsAreNotAnUncoveredMap() throws Exception {
        assertFalse(StaminaDialogPresence.onUncoveredMap(raw(image("/stamina/obtain-more-130-of-200.png"))));
        assertFalse(StaminaDialogPresence.onUncoveredMap(raw(image("/stamina/welcome-back-over-hud-20261227.png"))));
        assertFalse(StaminaDialogPresence.onUncoveredMap(null));
    }

    private BufferedImage image(String path) throws Exception {
        return ImageIO.read(Objects.requireNonNull(getClass().getResourceAsStream(path), path));
    }

    private static RawImageData raw(BufferedImage image) {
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

    @Test
    void obtainMoreFixtureLooksOpen() throws Exception {
        BufferedImage frame = ImageIO.read(Objects.requireNonNull(
                getClass().getResourceAsStream("/stamina/obtain-more-130-of-200.png")));
        assertTrue(StaminaDialogPresence.looksOpen(frame));
        assertTrue(StaminaDialogPresence.countLabelWhite(
                frame, dev.frostguard.engine.nav.CommonGameAreas.STAMINA_OCR_AREA)
                >= StaminaDialogPresence.OPEN_WHITE_MIN_PIXELS);
    }

    @Test
    void whitePixelThresholdSeparatesOpenFromClosed() {
        assertTrue(StaminaDialogPresence.looksOpen(80));
        assertTrue(StaminaDialogPresence.looksOpen(400));
        assertFalse(StaminaDialogPresence.looksOpen(0));
        assertFalse(StaminaDialogPresence.looksOpen(79));
    }

    @Test
    void blankFrameIsClosed() {
        BufferedImage blank = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        assertEquals(0, StaminaDialogPresence.countLabelWhite(
                blank, dev.frostguard.engine.nav.CommonGameAreas.STAMINA_OCR_AREA));
        assertFalse(StaminaDialogPresence.looksOpen(blank));
    }
}
