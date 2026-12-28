package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.city.ResearchSidebarQueue.Reading;
import dev.frostguard.tasks.city.ResearchSidebarQueue.State;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class ResearchSidebarQueueTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void readsTheRunningCountdownOverTheProgressBar() throws IOException {
        Reading reading = read("/city/research-sidebar-running-20261228.png");

        assertEquals(State.RUNNING, reading.state(), reading.text());
        assertEquals(Duration.ofMinutes(10).plusSeconds(45), reading.remaining());
    }

    @Test
    void keepsTheDayCountOfALongCountdown() throws IOException {
        Reading reading = read("/city/research-sidebar-running-days-20261222.png");

        assertEquals(State.RUNNING, reading.state(), reading.text());
        assertEquals(Duration.ofDays(1).plusHours(1).plusMinutes(20).plusSeconds(40), reading.remaining());
    }

    @Test
    void followsTheResearchRowWhenTheSidebarIsScrolled() throws IOException {
        Reading reading = read("/city/training-sidebar-scrolled-20261215.png");

        assertEquals(State.RUNNING, reading.state(), reading.text());
        assertEquals(Duration.ofDays(15).plusHours(3).plusMinutes(31).plusSeconds(49), reading.remaining());
    }

    @Test
    void readsAnIdleQueue() throws IOException {
        assertEquals(State.IDLE, read("/city/research-sidebar-idle-20261217.png").state());
    }

    @Test
    void readsTheUpgradeCountdownFromTheBuildingQueue() throws IOException {
        Reading reading = read("/city/research-sidebar-upgrading-20261228.png");

        assertEquals(State.UPGRADING, reading.state(), reading.text());
        assertEquals(Duration.ofDays(1).plusHours(16).plusMinutes(31).plusSeconds(54), reading.remaining());
    }

    @Test
    void aMissingResearchRowIsUnknown() throws IOException {
        Reading reading = read("/city/building-menu-research-hand-20261218.png");

        assertEquals(State.UNKNOWN, reading.state());
        assertNull(reading.remaining());
    }

    @Test
    void rejectsPartialCountdowns() {
        assertEquals(Duration.ofDays(1).plusHours(9), ResearchSidebarQueue.countdown("Id09:00:00"));
        assertNull(ResearchSidebarQueue.countdown("1:27:21"));
        assertNull(ResearchSidebarQueue.countdown("22:12:1"));
        assertNull(ResearchSidebarQueue.countdown("d09:00:00"));
        assertNull(ResearchSidebarQueue.countdown("Idl"));
    }

    @Test
    void upgradingWithoutACountdownUsesTheFallback() {
        assertEquals(Duration.ofHours(2), ResearchTimerPolicy.upgradeRecheckDelay(Duration.ofHours(4)));
        assertEquals(ResearchTimerPolicy.UPGRADE_FALLBACK_DELAY, ResearchTimerPolicy.upgradeRecheckDelay(null));
    }

    private static Reading read(String path) throws IOException {
        BufferedImage image;
        try (InputStream stream = ResearchSidebarQueueTest.class.getResourceAsStream(path)) {
            image = ImageIO.read(Objects.requireNonNull(stream, path));
        }
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return ResearchSidebarQueue.read(RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32));
    }
}
