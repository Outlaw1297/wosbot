package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class LifeEssenceIslandTest {

    @Test
    void aLoadedIslandShowsTheHeader() throws IOException {
        assertTrue(LifeEssenceIsland.headerVisible(resource(
                "/live-regressions-20260922/life-essence-available-marker.png")));
        assertTrue(LifeEssenceIsland.headerVisible(resource(
                "/live-regressions-20260818/life-essence-claim.png")));
        assertTrue(LifeEssenceIsland.headerVisible(resource(
                "/live-regressions-20260923/life-essence-partially-filled.png")));
    }

    @Test
    void theCityBeforeTheIslandLoadsIsNotReady() throws IOException {
        assertFalse(LifeEssenceIsland.headerVisible(resource(
                "/city/city-upgrade-marker-20261109.png")));
    }

    private static BufferedImage resource(String path) throws IOException {
        try (InputStream input = LifeEssenceIslandTest.class.getResourceAsStream(path)) {
            return ImageIO.read(input);
        }
    }
}
