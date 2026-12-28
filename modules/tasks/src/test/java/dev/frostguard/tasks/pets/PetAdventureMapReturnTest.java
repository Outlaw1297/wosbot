package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class PetAdventureMapReturnTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void closesARunningAdventureWithOneBack() {
        FakeScreen screen = new FakeScreen(1);

        assertTrue(PetAdventureMapReturn.returnToMap(screen).isFound());
        assertEquals(1, screen.backs);
    }

    @Test
    void closesSelectPetWithTwoBacks() {
        FakeScreen screen = new FakeScreen(2);

        assertTrue(PetAdventureMapReturn.returnToMap(screen).isFound());
        assertEquals(2, screen.backs);
    }

    @Test
    void leavesAVisibleMapAlone() {
        FakeScreen screen = new FakeScreen(0);

        assertTrue(PetAdventureMapReturn.returnToMap(screen).isFound());
        assertEquals(0, screen.backs);
    }

    @Test
    void stopsAfterBoundedBacks() {
        FakeScreen screen = new FakeScreen(5);

        assertFalse(PetAdventureMapReturn.returnToMap(screen).isFound());
        assertEquals(PetAdventureMapReturn.MAX_BACKS, screen.backs);
    }

    @Test
    void findsTheMapControlOnlyOnTheUncoveredMap() throws IOException {
        assertTrue(locate("/live-regressions-20260818/pet-adventure.png").isFound());
        assertTrue(locate("/pets/map-occupied-and-idle.png").isFound());
        assertFalse(locate("/pets/in-adventure-lv3.png").isFound());
        assertFalse(locate("/pets/stamina-obtain-more.png").isFound());
    }

    private static ImageSearchResultData locate(String path) throws IOException {
        try (InputStream stream = PetAdventureMapReturnTest.class.getResourceAsStream(path)) {
            return OpenCvPatternLocator.locatePattern(Objects.requireNonNull(stream, path).readAllBytes(),
                    TemplatesEnum.PETS_ALLY_TREASURE, PetAdventureMapReturn.AREA.topLeft(),
                    PetAdventureMapReturn.AREA.bottomRight(), PetAdventureMapReturn.THRESHOLD);
        }
    }

    private static final class FakeScreen implements PetAdventureMapReturn.Screen {
        private int overlays;
        private int backs;

        private FakeScreen(int overlays) {
            this.overlays = overlays;
        }

        @Override
        public ImageSearchResultData locateAllyTreasure() {
            return overlays == 0 ? ImageSearchResultData.hit(625, 1214, 99) : ImageSearchResultData.miss();
        }

        @Override
        public void pressBack() {
            if (overlays == 0) {
                throw new AssertionError("Back pressed on the map");
            }
            backs++;
            overlays--;
        }
    }
}
