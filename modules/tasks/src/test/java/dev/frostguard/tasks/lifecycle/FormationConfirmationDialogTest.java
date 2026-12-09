package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.vision.match.OpenCvPatternLocator;

class FormationConfirmationDialogTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void detectsTitleAndExitFromOvernightBlockedFrame() throws IOException {
        FormationConfirmationDialog.Evidence evidence = FormationConfirmationDialog.inspect(
                bytes("/startup/formation-confirmation-20261208.png"));

        assertTrue(evidence.detected(),
                "title=" + evidence.title().getMatchScore()
                        + " exit=" + evidence.exit().getMatchScore());
        assertTrue(evidence.exit().hasMatchedArea());
    }

    @Test
    void detectsAlternateOvernightFormationFrame() throws IOException {
        FormationConfirmationDialog.Evidence evidence = FormationConfirmationDialog.inspect(
                bytes("/startup/formation-confirmation-alt-20261208.png"));

        assertTrue(evidence.detected(),
                "title=" + evidence.title().getMatchScore()
                        + " exit=" + evidence.exit().getMatchScore());
    }

    @Test
    void rejectsWelcomeBackAndMandatoryUpdate() throws IOException {
        for (String path : new String[] {
                "/startup/welcome-back-dialog-20260821.png",
                "/startup/mandatory-update-dialog-20260820.png" }) {
            FormationConfirmationDialog.Evidence evidence = FormationConfirmationDialog.inspect(bytes(path));
            assertFalse(evidence.detected(), path);
        }
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = FormationConfirmationDialogTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }
}
