package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BuildingQueueIdleFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // The locator loads the library again on first use when this early load is unavailable.
        }
    }

    @Test
    void idleTemplateMatchesTheVisibleBuildingQueueLabel() throws IOException {
        byte[] frame = resource("/city/building-queue-idle-20261110.png");

        var idle = OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.MARCH_QUEUE_STATUS_IDLE,
                new PointData(95, 370), new PointData(358, 407), 88);
        assertTrue(idle.isFound(), idle.toString());
        assertTrue(idle.getPoint().getX() >= 180 && idle.getPoint().getX() <= 280, idle.toString());
        assertTrue(idle.getPoint().getY() >= 370 && idle.getPoint().getY() <= 407, idle.toString());

        var busyRow = OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.MARCH_QUEUE_STATUS_IDLE,
                new PointData(95, 443), new PointData(358, 480), 88);
        assertFalse(busyRow.isFound(), busyRow.toString());
    }

    @Test
    void prioritiseFurnaceSharesTheCityUpgradeIdleBounds() throws IOException {
        byte[] frame = resource("/city/building-queue-idle-20261110.png");
        var idle = OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.MARCH_QUEUE_STATUS_IDLE,
                new PointData(95, 370), new PointData(358, 407), 88);
        assertTrue(idle.isFound(), idle.toString());
    }

    private static byte[] resource(String path) throws IOException {
        try (var input = Objects.requireNonNull(BuildingQueueIdleFrameTest.class.getResourceAsStream(path))) {
            return input.readAllBytes();
        }
    }
}
