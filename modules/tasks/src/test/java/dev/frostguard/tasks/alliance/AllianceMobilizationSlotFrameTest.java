package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.TASK_TYPE_ICONS;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.TASK_TYPE_KEYS;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.isNearBonus;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.isSameSlot;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.runningBarArea;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.taskIconArea;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Frame from 2026-12-21: the 200% slot holds a Chief Gear material task and the 120% slot holds
 * Train Troops.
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
    void recognizesTheChiefGearMaterialIconInThe200PercentSlot() throws IOException {
        byte[] frame = resource(FRAME);
        PointData bonus200 = locate(frame, TemplatesEnum.AM_200_PERCENT).getPoint();

        assertEquals(List.of(TemplatesEnum.AM_CHIEF_GEAR_SCORE), taskTypes(frame, bonus200));
    }

    @Test
    void recognizesEachNewMissionIconAsOnlyItsOwnType() throws IOException {
        assertIcon("expert-skill-speedups-20261222", TemplatesEnum.AM_EXPERT_SKILL_SPEEDUPS);
        assertIcon("expert-sigils-20261222", TemplatesEnum.AM_EXPERT_SIGILS);
        assertIcon("books-of-knowledge-20261226", TemplatesEnum.AM_BOOKS_OF_KNOWLEDGE);
        assertIcon("fire-crystal-points-20261222", TemplatesEnum.AM_FIRE_CRYSTAL);
        assertIcon("chief-charm-material-20261224", TemplatesEnum.AM_CHIEF_GEAR_CHARM);
        assertIcon("pet-advancement-20261225", TemplatesEnum.AM_PET_ADVANCEMENT);
        assertIcon("advanced-wild-marks-20261225", TemplatesEnum.AM_ADVANCED_WILD_MARKS);
    }

    @Test
    void everyIconMapsToAConfigurableTaskType() {
        assertEquals(TASK_TYPE_KEYS.keySet(), new HashSet<>(TASK_TYPE_ICONS.values()));
    }

    @Test
    void findsTheRunningTimerBarButNotTheCardEdgeOfAnOverdueMission() throws IOException {
        byte[] running = resource("/alliance/mobilization-running-20261225.png");
        byte[] overdue = resource("/alliance/mobilization-overdue-20261226.png");

        assertTrue(runningBar(running, new PointData(83, 632)).isFound());
        assertFalse(runningBar(running, new PointData(404, 634)).isFound());
        assertFalse(runningBar(overdue, new PointData(85, 634)).isFound());
    }

    private static void assertIcon(String name, TemplatesEnum expected) throws IOException {
        byte[] frame = resource("/alliance/mobilization-icon-" + name + ".png");
        PointData bonus = locate(frame, TemplatesEnum.AM_120_PERCENT).getPoint();
        assertEquals(List.of(expected), taskTypes(frame, bonus), name);
    }

    private static List<TemplatesEnum> taskTypes(byte[] frame, PointData bonus) {
        AreaData area = taskIconArea(bonus);
        List<TemplatesEnum> found = new ArrayList<>();
        for (Map.Entry<TemplatesEnum, TemplatesEnum> icon : TASK_TYPE_ICONS.entrySet()) {
            ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(frame, icon.getKey().resourcePath(),
                    area.topLeft(), area.bottomRight(), RUNTIME_THRESHOLD);
            if (hit.isFound() && isNearBonus(bonus, hit.getPoint())) {
                found.add(icon.getValue());
            }
        }
        return found;
    }

    private static ImageSearchResultData runningBar(byte[] frame, PointData bonus) {
        AreaData area = runningBarArea(bonus);
        return OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.AM_BAR_X.resourcePath(),
                area.topLeft(), area.bottomRight(), RUNTIME_THRESHOLD);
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
        assertEquals(List.of(TemplatesEnum.AM_TRAIN_TROOPS), taskTypes(frame, bonus120));
    }

    private static ImageSearchResultData locate(byte[] frame, TemplatesEnum template) {
        ImageSearchResultData hit = OpenCvPatternLocator.locatePattern(
                frame, template.resourcePath(), SCREEN_TOP_LEFT, SCREEN_BOTTOM_RIGHT, RUNTIME_THRESHOLD);
        assertTrue(hit.isFound(), template + " should be visible in the frame: " + hit);
        return hit;
    }

    private static byte[] resource(String path) throws IOException {
        try (var stream = AllianceMobilizationSlotFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
        }
    }
}
