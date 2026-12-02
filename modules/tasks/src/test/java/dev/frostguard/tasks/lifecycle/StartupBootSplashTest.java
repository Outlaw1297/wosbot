package dev.frostguard.tasks.lifecycle;

import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupBootSplashTest {

    @Test
    void contentUpdateSplashIsStillBooting() throws IOException {
        try (InputStream input = Objects.requireNonNull(
                StartupBootSplashTest.class.getResourceAsStream(
                        "/lifecycle/startup-content-update-splash.png"))) {
            BufferedImage splash = ImageIO.read(input);
            assertTrue(StartupBootSplash.stillLoading(splash));
        }
    }

    @Test
    void blankFrameIsNotStillBooting() {
        assertFalse(StartupBootSplash.stillLoading(new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB)));
        assertFalse(StartupBootSplash.stillLoading(null));
    }
}
