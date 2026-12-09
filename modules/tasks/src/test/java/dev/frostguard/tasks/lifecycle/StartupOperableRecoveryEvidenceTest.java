package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.vision.match.OpenCvPatternLocator;

class StartupOperableRecoveryEvidenceTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void detectsSystemUiAnrCloseApp() throws IOException {
        SystemUiAnrDialog.Evidence evidence = SystemUiAnrDialog.inspect(
                bytes("/startup/system-ui-anr-20261208.png"));
        assertTrue(evidence.detected(),
                "title=" + evidence.title().getMatchScore()
                        + " close=" + evidence.closeApp().getMatchScore());
    }

    @Test
    void detectsAndroidLauncherSearchGames() throws IOException {
        AndroidLauncherScreen.Evidence evidence = AndroidLauncherScreen.inspect(
                bytes("/startup/android-launcher-20261208.png"));
        assertTrue(evidence.detected(), "score=" + evidence.searchGames().getMatchScore());
    }

    @Test
    void detectsTrekHubBackWithPathOcrHint() throws IOException {
        TrekHubScreen.Evidence evidence = TrekHubScreen.inspect(
                bytes("/startup/trek-hub-frontier-20261208.png"),
                "Frontier Trek Tundra Trek");
        assertTrue(evidence.detected(), "back=" + evidence.backArrow().getMatchScore());
    }

    @Test
    void trekHubWithoutPathHintIsNotDetected() throws IOException {
        TrekHubScreen.Evidence evidence = TrekHubScreen.inspect(
                bytes("/startup/trek-hub-frontier-20261208.png"),
                "");
        assertFalse(evidence.detected());
    }

    @Test
    void launcherIsNotFormationOrAnr() throws IOException {
        byte[] launcher = bytes("/startup/android-launcher-20261208.png");
        assertFalse(FormationConfirmationDialog.inspect(launcher).detected());
        assertFalse(SystemUiAnrDialog.inspect(launcher).detected());
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = StartupOperableRecoveryEvidenceTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, path).readAllBytes();
        }
    }
}
