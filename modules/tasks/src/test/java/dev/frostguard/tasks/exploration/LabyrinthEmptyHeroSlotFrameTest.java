package dev.frostguard.tasks.exploration;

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
 * Dec 7 Land of Heroes Deploy blockers stayed on an empty third-hero + slot.
 * That empty slot must match before Deploy is treated as ready.
 */
class LabyrinthEmptyHeroSlotFrameTest {

    private static final PointData HERO_TL = new PointData(60, 160);
    private static final PointData HERO_BR = new PointData(660, 420);

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded.
        }
    }

    @Test
    void emptyHeroSlotMatchesLanaDeployBlocker() throws IOException {
        assertEmptySlotMatches("/exploration/labyrinth-deploy-empty-hero-20261208.png");
    }

    @Test
    void emptyHeroSlotMatchesMalloryDeployBlocker() throws IOException {
        assertEmptySlotMatches("/exploration/labyrinth-deploy-empty-hero-mallory-20261208.png");
    }

    private static void assertEmptySlotMatches(String path) throws IOException {
        byte[] frame = resource(path);
        ImageSearchResultData empty = OpenCvPatternLocator.locatePattern(
                frame, "/templates/labyrinth/emptyHeroSlot.png", HERO_TL, HERO_BR, 0);
        assertTrue(empty.getMatchScore() >= 85,
                path + " empty hero slot score=" + empty.getMatchScore());
    }

    private static byte[] resource(String path) throws IOException {
        try (InputStream in = LabyrinthEmptyHeroSlotFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(in, path).readAllBytes();
        }
    }
}
