package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class CityUpgradeMarkerTest {

    @Test
    void tapsTheHammerBubbleOnTheGuidedBuilding() throws IOException {
        PointData marker = CityUpgradeMarker.locate(frame("/city/city-upgrade-marker-20261109.png"));

        assertTrue(marker.getX() >= 340 && marker.getX() <= 380, marker.toString());
        assertTrue(marker.getY() >= 550 && marker.getY() <= 600, marker.toString());
    }

    @Test
    void ignoresAWhiteIconWithoutTheDarkHammer() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 580, 270, 640, 320, 0xF4F4F4);
        fill(frame, 336, 548, 386, 608, 0xF7F7F7);
        fill(frame, 344, 556, 378, 600, 0x2A2424);

        PointData marker = CityUpgradeMarker.locate(frame);

        assertTrue(marker.getX() >= 340 && marker.getX() <= 380, marker.toString());
        assertTrue(marker.getY() >= 550 && marker.getY() <= 600, marker.toString());
    }

    @Test
    void returnsNullWhenTheCityHasNoUpgradeMarker() {
        BufferedImage frame = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(frame, 100, 400, 180, 470, 0xF4F4F4);

        assertNull(CityUpgradeMarker.locate(frame));
    }

    private static void fill(BufferedImage frame, int x0, int y0, int x1, int y1, int rgb) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) {
                frame.setRGB(x, y, rgb);
            }
        }
    }

    private static BufferedImage frame(String path) throws IOException {
        try (InputStream stream = CityUpgradeMarkerTest.class.getResourceAsStream(path)) {
            return ImageIO.read(Objects.requireNonNull(stream, path));
        }
    }
}
