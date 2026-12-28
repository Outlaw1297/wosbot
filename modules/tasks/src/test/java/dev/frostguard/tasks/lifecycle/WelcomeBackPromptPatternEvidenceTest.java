package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.WelcomeBackDialog;
import dev.frostguard.engine.helper.WelcomeBackDialog.Evidence;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WelcomeBackPromptPatternEvidenceTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void detectsTitleAndConcreteConfirmTargetFromSavedFrame() throws IOException {
        Evidence evidence = inspect("/startup/welcome-back-dialog-20260821.png");

        assertTrue(evidence.detected());
        assertTrue(evidence.confirm().hasMatchedArea());
    }

    @Test
    void detectsWelcomeBackFromInitializeBlockedSnapshot() throws IOException {
        // Live 4 Dec 2026 unknown-startup-blocker frame was Welcome back with Confirm.
        Evidence evidence = inspect("/startup/welcome-back-dialog-20261204-blocked.png");

        assertTrue(evidence.title().isFound(),
                "title score=" + evidence.title().getMatchScore());
        assertTrue(evidence.confirm().isFound(),
                "confirm score=" + evidence.confirm().getMatchScore());
        assertTrue(evidence.confirm().hasMatchedArea());
    }

    @Test
    void rejectsMandatoryUpdateAndResourceDownloadDialogs() throws IOException {
        for (String path : new String[] {
                "/startup/mandatory-update-dialog-20260820.png",
                "/startup/resource-download-prompt-20260817.png" }) {
            assertFalse(inspect(path).detected(), path);
        }
    }

    private static Evidence inspect(String path) throws IOException {
        try (InputStream stream = WelcomeBackPromptPatternEvidenceTest.class.getResourceAsStream(path)) {
            BufferedImage image = ImageIO.read(Objects.requireNonNull(stream, "Missing test resource: " + path));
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
            return WelcomeBackDialog.inspect(RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32));
        }
    }
}
