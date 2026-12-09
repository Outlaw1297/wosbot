package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class BuildingQueuePanelTest {

    @Test
    void theOpenQueueHeaderMeansTheMenuIsAlreadyOpen() {
        BufferedImage image = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(image, new Color(34, 54, 94));
        assertTrue(BuildingQueuePanel.navyPixels(image) >= BuildingQueuePanel.MIN_NAVY_PIXELS);
        assertTrue(BuildingQueuePanel.isOpen(image));
    }

    @Test
    void theCityBehindAClosedMenuIsNotTheQueuePanel() {
        BufferedImage image = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
        fill(image, new Color(128, 167, 244));
        assertFalse(BuildingQueuePanel.isOpen(image));
    }

    @Test
    void openBuildingQueueFixtureIsDetected() throws IOException {
        BufferedImage image = load("/city/building-queue-idle-20261110.png");
        assertTrue(BuildingQueuePanel.navyPixels(image) >= BuildingQueuePanel.MIN_NAVY_PIXELS);
        assertTrue(BuildingQueuePanel.isOpen(image));
    }

    @Test
    void selectedCityBuildingWithoutQueueMenuIsNotDetected() throws IOException {
        BufferedImage image = load("/city/city-upgrade-action-20261109.png");
        assertTrue(BuildingQueuePanel.navyPixels(image) < BuildingQueuePanel.MIN_NAVY_PIXELS,
                "navy=" + BuildingQueuePanel.navyPixels(image));
        assertFalse(BuildingQueuePanel.isOpen(image));
    }

    private static BufferedImage load(String path) throws IOException {
        try (var input = Objects.requireNonNull(BuildingQueuePanelTest.class.getResourceAsStream(path))) {
            return ImageIO.read(input);
        }
    }

    private static void fill(BufferedImage image, Color color) {
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(
                BuildingQueuePanel.HEADER.topLeft().getX(),
                BuildingQueuePanel.HEADER.topLeft().getY(),
                BuildingQueuePanel.HEADER.bottomRight().getX() - BuildingQueuePanel.HEADER.topLeft().getX(),
                BuildingQueuePanel.HEADER.bottomRight().getY() - BuildingQueuePanel.HEADER.topLeft().getY());
        graphics.dispose();
    }
}
