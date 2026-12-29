package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/** Frames from 22 Dec 2026, when story scenes blocked startup on three profiles for hours. */
class StorySceneSkipDetectionTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"story-scene-bill-20261222.png", "story-scene-sean-20261222.png"})
    void findsTheSkipControlOnStoryScenes(String fixture) throws IOException {
        ImageSearchResultData skip = InitializeRoutine.locateStorySceneSkip(frame(fixture));

        assertTrue(skip.isFound(), fixture);
        assertTrue(skip.getMatchScore() >= 97, () -> fixture + " scored " + skip.getMatchScore());
        assertEquals(631, skip.getPoint().getX(), 4);
        assertEquals(95, skip.getPoint().getY(), 4);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "android-launcher-20261208.png",
            "arena-expedition-def-lineup-hand-20261214.png",
            "closeable-offer-overlay-20260821.png",
            "formation-confirmation-20261208.png",
            "getting-popular-dialog-20261104.png",
            "logged-in-elsewhere-tips-20261213.png",
            "mandatory-update-dialog-20260820.png",
            "myriad-bazaar-overlay-20261017.png",
            "resource-download-prompt-20260817.png",
            "story-choice-20261222.png",
            "system-ui-anr-20261208.png",
            "trek-hub-frontier-20261208.png",
            "welcome-back-dialog-20260821.png",
            "welcome-back-dialog-20261204-blocked.png"})
    void doesNotTapSkipOnOtherStartupScreens(String fixture) throws IOException {
        assertFalse(InitializeRoutine.locateStorySceneSkip(frame(fixture)).isFound(), fixture);
    }

    @Test
    void leavesReplyChoicesToTheOperatorEvenWithASkipControl() throws IOException {
        BufferedImage scene = image("story-scene-bill-20261222.png");
        scene.createGraphics().drawImage(
                image("story-choice-20261222.png").getSubimage(0, 600, 720, 410), 0, 600, null);

        assertFalse(InitializeRoutine.locateStorySceneSkip(capture(scene)).isFound());
    }

    @Test
    void storyScenesHaveNoCloseControlThatWouldBeTappedInstead() throws IOException {
        assertTrue(InitializeRoutine.locateCloseableStartupControls(frame("story-scene-bill-20261222.png")).isEmpty());
        assertTrue(InitializeRoutine.locateCloseableStartupControls(frame("story-scene-sean-20261222.png")).isEmpty());
    }

    private static RawImageData frame(String name) throws IOException {
        return capture(image(name));
    }

    private static BufferedImage image(String name) throws IOException {
        try (InputStream stream = StorySceneSkipDetectionTest.class.getResourceAsStream("/startup/" + name)) {
            return ImageIO.read(Objects.requireNonNull(stream, "Missing test resource: " + name));
        }
    }

    private static RawImageData capture(BufferedImage image) {
        byte[] pixels = new byte[image.getWidth() * image.getHeight() * 4];
        for (int y = 0, offset = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++, offset += 4) {
                int argb = image.getRGB(x, y);
                pixels[offset] = (byte) (argb >> 16);
                pixels[offset + 1] = (byte) (argb >> 8);
                pixels[offset + 2] = (byte) argb;
                pixels[offset + 3] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(pixels, image.getWidth(), image.getHeight(), 32);
    }
}
