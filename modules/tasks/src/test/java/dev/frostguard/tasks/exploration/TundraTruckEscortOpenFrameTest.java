package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/**
 * Remaining-count failures captured Escort open instead of My Truck. The Escort
 * template must match that frame so Back can restore the departure line.
 */
class TundraTruckEscortOpenFrameTest {

    private static final PointData FULL_TL = new PointData(0, 0);
    private static final PointData FULL_BR = new PointData(720, 1280);

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded.
        }
    }

    @Test
    void escortButtonMatchesRemainingCountFailureFrame() throws IOException {
        byte[] frame = resource("/exploration/tundra-truck-escort-open-20261207.png");
        ImageSearchResultData escort = OpenCvPatternLocator.locatePattern(
                frame, "/templates/tundratruck/tundraTruckEscort.png", FULL_TL, FULL_BR, 0);
        assertTrue(escort.getMatchScore() >= 80,
                "Escort template should match the open setup dialog: " + escort.getMatchScore());
        assertNull(TundraTruckEventRoutine.parseTruckCount("Escort"));
    }

    private static byte[] resource(String path) throws IOException {
        try (InputStream in = TundraTruckEscortOpenFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(in, path).readAllBytes();
        }
    }
}
