package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import org.junit.jupiter.api.Test;

class FurnaceConfirmButtonTest {

    @Test
    void theMeasuredGreyUpgradeFillIsNotTapped() {
        BufferedImage image = screen();
        fill(image, FurnaceConfirmButton.LEFT, FurnaceConfirmButton.TOP,
                FurnaceConfirmButton.RIGHT, FurnaceConfirmButton.BOTTOM,
                new Color(105, 112, 121));
        assertEquals(0, FurnaceConfirmButton.bluePixels(image));
        assertFalse(FurnaceConfirmButton.isEnabled(image));
    }

    @Test
    void anEnabledBlueUpgradeFillIsTapped() {
        BufferedImage image = screen();
        fill(image, FurnaceConfirmButton.LEFT, FurnaceConfirmButton.TOP,
                FurnaceConfirmButton.RIGHT, FurnaceConfirmButton.BOTTOM,
                new Color(77, 163, 249));
        assertTrue(FurnaceConfirmButton.bluePixels(image) >= FurnaceConfirmButton.MIN_BLUE_PIXELS);
        assertTrue(FurnaceConfirmButton.isEnabled(image));
    }

    @Test
    void finishAndThePaleDialogDoNotCountAsTheUpgradeButton() {
        BufferedImage image = screen();
        fill(image, 0, 0, 720, 1280, new Color(220, 230, 245));
        fill(image, 40, FurnaceConfirmButton.TOP, 360, FurnaceConfirmButton.BOTTOM,
                new Color(75, 159, 245));
        fill(image, 500, 1190, 580, 1210, Color.WHITE);
        assertFalse(FurnaceConfirmButton.isEnabled(image));
    }

    private static BufferedImage screen() {
        return new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);
    }

    private static void fill(BufferedImage image, int left, int top, int right, int bottom, Color color) {
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(left, top, right - left, bottom - top);
        graphics.dispose();
    }
}
