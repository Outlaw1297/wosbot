package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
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
