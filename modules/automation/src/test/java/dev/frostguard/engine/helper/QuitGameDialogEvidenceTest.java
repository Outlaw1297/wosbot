package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class QuitGameDialogEvidenceTest {

    private static final PointData FULL_TOP_LEFT = new PointData(0, 0);
    private static final PointData FULL_BOTTOM_RIGHT = new PointData(719, 1279);

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void liveHealQuitDialogMatchesQuitGameTemplate() throws IOException {
        byte[] frame = bytes("/system/quitGameDialog-heal-20261213.png");
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                frame, TemplatesEnum.QUIT_GAME_DIALOG.getTemplate(),
                FULL_TOP_LEFT, FULL_BOTTOM_RIGHT, QuitDialogGuard.DETECTION_THRESHOLD);
        assertTrue(hit.isFound(), () -> "Quit dialog template missed live heal fixture: " + hit);
    }

    private static byte[] bytes(String path) throws IOException {
        try (InputStream stream = QuitGameDialogEvidenceTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
        }
    }
}
