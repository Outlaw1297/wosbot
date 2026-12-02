package dev.frostguard.engine.nav;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

class SidebarHideCompletedBoxTest {

    @Test
    void checkedFooterBoxIsTheGreenSquareOnTheHideOnFrame() throws IOException {
        SidebarHideCompletedBox.Control box = SidebarHideCompletedBox.locate(frame(
                "/navigation/sidebar-dynamic-20260821/daily-hide-on.png"));

        assertEquals(SidebarHideCompletedBox.State.CHECKED, box.state());
        assertTrue(box.center().getX() >= 390 && box.center().getX() <= 420, box.center().toString());
        assertTrue(box.center().getY() >= 885 && box.center().getY() <= 915, box.center().toString());
    }

    @Test
    void clearFooterBoxIsTheEmptySquareOnTheHideOffFrame() throws IOException {
        SidebarHideCompletedBox.Control box = SidebarHideCompletedBox.locate(frame(
                "/navigation/sidebar-dynamic-20260821/daily-hide-off.png"));

        assertEquals(SidebarHideCompletedBox.State.UNCHECKED, box.state());
        assertTrue(box.center().getX() >= 390 && box.center().getX() <= 420, box.center().toString());
        assertTrue(box.center().getY() >= 885 && box.center().getY() <= 920, box.center().toString());
    }

    @Test
    void dailyFramesThatAreNotAtTheFooterHaveNoCheckbox() throws IOException {
        assertEquals(SidebarHideCompletedBox.State.ABSENT, SidebarHideCompletedBox.locate(frame(
                "/navigation/sidebar-dynamic-20260821/daily-top.png")).state());
        assertEquals(SidebarHideCompletedBox.State.ABSENT, SidebarHideCompletedBox.locate(frame(
                "/navigation/sidebar-update-20260817/daily-bottom.png")).state());
        assertNull(SidebarHideCompletedBox.locate(null).center());
    }

    private static BufferedImage frame(String path) throws IOException {
        try (InputStream stream = SidebarHideCompletedBoxTest.class.getResourceAsStream(path)) {
            return ImageIO.read(stream);
        }
    }
}
