package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import java.io.IOException;
import java.util.Objects;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class CrystalLaboratoryAnchorFrameTest {

    private static final String CLEAR = "/navigation/crystal-laboratory/building-anchor.png";
    private static final String SNOW = "/navigation/crystal-laboratory/building-anchor-snow-20261229.png";
    private static final String SNOW_PARTICLE =
            "/navigation/crystal-laboratory/building-anchor-snow-particle-20261206.png";
    private static final String ABSENT = "/navigation/crystal-laboratory/building-anchor-absent-city-20261229.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void findsTheStaticBuildingAnchorInsideItsMeasuredCityRegion() throws IOException {
        ImageSearchResultData anchor = NavigationHelper.matchCrystalLabBuildingAnchor(resource(CLEAR));

        assertAnchorInsideRegion(anchor);
    }

    @Test
    void findsTheSnowWashedBuildingWhenTheMonoGemFallsBelowNinety() throws IOException {
        byte[] frame = resource(SNOW);
        ImageSearchResultData mono = OpenCvPatternLocator.locatePatternMono(
                frame,
                TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.topLeft(),
                NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight(),
                NavigationHelper.CRYSTAL_LAB_ANCHOR_MONO_THRESHOLD);

        assertFalse(mono.isFound(), () -> "Snow frame should miss the mono threshold: " + mono);
        assertAnchorInsideRegion(NavigationHelper.matchCrystalLabBuildingAnchor(frame));
    }

    @Test
    void findsTheBuildingWhenASnowParticleCoversTheGem() throws IOException {
        byte[] frame = resource(SNOW_PARTICLE);
        ImageSearchResultData mono = OpenCvPatternLocator.locatePatternMono(
                frame,
                TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.topLeft(),
                NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight(),
                NavigationHelper.CRYSTAL_LAB_ANCHOR_MONO_THRESHOLD);

        assertFalse(mono.isFound(), () -> "Particle frame should miss the mono threshold: " + mono);
        assertAnchorInsideRegion(NavigationHelper.matchCrystalLabBuildingAnchor(frame));
    }

    @Test
    void rejectsACityRegionThatIsNotTheCrystalLaboratory() throws IOException {
        ImageSearchResultData anchor = NavigationHelper.matchCrystalLabBuildingAnchor(resource(ABSENT));

        assertFalse(anchor.isFound(), () -> "Non-lab city region should stay unmatched: " + anchor);
    }

    private static void assertAnchorInsideRegion(ImageSearchResultData anchor) {
        assertTrue(anchor.isFound(), () -> "Anchor should be detected: " + anchor);
        assertTrue(anchor.getX() >= NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.topLeft().getX());
        assertTrue(anchor.getX() <= NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight().getX());
        assertTrue(anchor.getY() >= NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.topLeft().getY());
        assertTrue(anchor.getY() <= NavigationHelper.CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight().getY());
    }

    private static byte[] resource(String path) throws IOException {
        try (var stream = CrystalLaboratoryAnchorFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing test resource: " + path).readAllBytes();
        }
    }
}
