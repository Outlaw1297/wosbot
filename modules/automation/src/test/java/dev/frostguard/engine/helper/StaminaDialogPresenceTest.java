package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class StaminaDialogPresenceTest {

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
