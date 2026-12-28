package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.vision.match.OpenCvPatternLocator;

class TundraTrekControlsTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void detectsLockedIdleAndAuto() throws IOException {
        byte[] frame = resource("trek-controls-locked-20261227");

        assertTrue(locks(frame).blocksAll());
        assertFalse(TundraTrekControls.hasConfirmFill(image(frame)));
    }

    @Test
    void detectsTheDimmedIdleLockBehindAnOpenEvent() throws IOException {
        TundraTrekControls.Locks locks = locks(resource("trek-event-skip-20261227"));

        assertTrue(locks.idle());
        assertTrue(locks.eventOpen());
    }

    @Test
    void detectsDimmedLocksBehindTheStartGamePrompt() throws IOException {
        byte[] frame = resource("trek-start-game-20261227");

        assertTrue(locks(frame).blocksAll());
        assertTrue(TundraTrekControls.hasConfirmFill(image(frame)));
    }

    @Test
    void acceptsOnlyAutoDialogWording() {
        assertTrue(TundraTrekControls.isAutoDialogText("Auto-manage options and mini-games"));
        assertFalse(TundraTrekControls.isAutoDialogText("Start Game"));
        assertFalse(TundraTrekControls.isAutoDialogText("more treks to unlock"));
    }

    private static TundraTrekControls.Locks locks(byte[] frame) {
        return TundraTrekControls.locks((template, area) -> OpenCvPatternLocator.locatePattern(
                frame, template, area.topLeft(), area.bottomRight(), TundraTrekControls.THRESHOLD));
    }

    private static BufferedImage image(byte[] frame) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(frame));
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream stream = TundraTrekControlsTest.class.getResourceAsStream("/tundra/" + name + ".png")) {
            return Objects.requireNonNull(stream, name).readAllBytes();
        }
    }
}
