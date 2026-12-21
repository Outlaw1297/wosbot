package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.List;
import java.util.Objects;

import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.TASK_TYPE_TEMPLATES;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.isNearBonus;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.isSameSlot;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Frame from 2026-12-21: the 200% slot holds a gold-coin task that has no template, and the 120% slot
 * holds Train Troops. Before the fix the routine stopped at the unrecognized 200% task and never
 * refreshed it or looked at the 120% slot.
 */
class AllianceMobilizationSlotFrameTest {

    private static final String FRAME = "/alliance/mobilization-unrecognized-200-train-troops-120-20261221.png";
    private static final PointData SCREEN_TOP_LEFT = new PointData(0, 0);
    private static final PointData SCREEN_BOTTOM_RIGHT = new PointData(720, 1280);
    private static final double RUNTIME_THRESHOLD = 85;

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void noKnownTaskTypeMatchesThe200PercentSlot() throws IOException {
        byte[] frame = resource(FRAME);
        PointData bonus200 = locate(frame, TemplatesEnum.AM_200_PERCENT).getPoint();

        for (TemplatesEnum template : TASK_TYPE_TEMPLATES) {
            for (ImageSearchResultData hit : locateAll(frame, template)) {
                assertFalse(isNearBonus(bonus200, hit.getPoint()),
                        template + " unexpectedly matched the unrecognized 200% task: " + hit);
            }
        }
    }

    @Test
    void the120PercentSlotIsStillFoundAndRecognizedBesideIt() throws IOException {
        byte[] frame = resource(FRAME);
        PointData bonus200 = locate(frame, TemplatesEnum.AM_200_PERCENT).getPoint();

        List<ImageSearchResultData> slots120 = OpenCvPatternLocator.locateAllPatterns(
                        frame, TemplatesEnum.AM_120_PERCENT.resourcePath(),
                        SCREEN_TOP_LEFT, SCREEN_BOTTOM_RIGHT, RUNTIME_THRESHOLD, 2)
                .stream()
                .filter(hit -> !isSameSlot(bonus200, hit.getPoint()))
                .toList();

        assertEquals(1, slots120.size(), "Expected only the right-hand 120% slot: " + slots120);
        PointData bonus120 = slots120.get(0).getPoint();
        assertTrue(locateAll(frame, TemplatesEnum.AM_TRAIN_TROOPS).stream()
                        .anyMatch(hit -> isNearBonus(bonus120, hit.getPoint())),
                "Train Troops should be recognized in the 120% slot at " + bonus120);
    }

    private static ImageSearchResultData locate(byte[] frame, TemplatesEnum template) {
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                frame, template.resourcePath(), SCREEN_TOP_LEFT, SCREEN_BOTTOM_RIGHT, RUNTIME_THRESHOLD);
        assertTrue(hit.isFound(), template + " should be visible in the frame: " + hit);
        return hit;
    }

    private static List<ImageSearchResultData> locateAll(byte[] frame, TemplatesEnum template) {
        return OpenCvPatternLocator.locateAllPatterns(
                frame, template.resourcePath(), SCREEN_TOP_LEFT, SCREEN_BOTTOM_RIGHT, RUNTIME_THRESHOLD, 5);
    }

    private static byte[] resource(String path) throws IOException {
        try (var stream = AllianceMobilizationSlotFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
        }
    }
}
