package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.RawImageData;

/** Frames from 22 Dec 2026, when a scene without a Skip control blocked startup for hours. */
class ChatSceneClassifierTest {

    private static final String LEFT = "startup/chat-scene-left-speaker-20261222.png";
    private static final String RIGHT = "startup/chat-scene-right-speaker-20261222.png";
    private static final String OTHER = "startup/welcome-back-dialog-20260821.png";

    @ParameterizedTest
    @ValueSource(strings = {LEFT, RIGHT})
    void recognizesAMessageFromEitherSide(String fixture) throws IOException {
        assertTrue(ChatSceneClassifier.isChatMessage(frame(fixture)), fixture);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "live-regressions-20260818/land-of-heroes.png",
            "experts/expert-list-unselected-20261203.png",
            "startup/android-launcher-20261208.png",
            "startup/arena-expedition-def-lineup-hand-20261214.png",
            "startup/closeable-offer-overlay-20260821.png",
            "startup/formation-confirmation-20261208.png",
            "startup/getting-popular-dialog-20261104.png",
            "startup/logged-in-elsewhere-tips-20261213.png",
            "startup/mandatory-update-dialog-20260820.png",
            "startup/myriad-bazaar-overlay-20261017.png",
            "startup/resource-download-prompt-20260817.png",
            "startup/story-choice-20261222.png",
            "startup/story-scene-bill-20261222.png",
            "startup/story-scene-sean-20261222.png",
            "startup/system-ui-anr-20261208.png",
            "startup/trek-hub-frontier-20261208.png",
            OTHER,
            "startup/welcome-back-dialog-20261204-blocked.png"})
    void doesNotTapOtherScreens(String fixture) throws IOException {
        assertFalse(ChatSceneClassifier.isChatMessage(frame(fixture)), fixture);
    }

    @Test
    void doesNotTapWithoutAFrame() {
        AtomicInteger taps = new AtomicInteger();
        assertEquals(0, ChatSceneClassifier.advance(() -> null, taps::incrementAndGet, 12));
        assertEquals(0, taps.get());
    }

    @Test
    void stopsTappingAsSoonAsTheMessagesEnd() throws IOException {
        Deque<RawImageData> frames = new ArrayDeque<>(
                List.of(frame(LEFT), frame(RIGHT), frame(LEFT), frame(RIGHT), frame(OTHER), frame(LEFT)));
        AtomicInteger taps = new AtomicInteger();

        assertEquals(4, ChatSceneClassifier.advance(frames::poll, taps::incrementAndGet, 12));
        assertEquals(4, taps.get());
        assertEquals(1, frames.size());
    }

    @Test
    void givesUpWhenAMessageNeverGoesAway() throws IOException {
        RawImageData stuck = frame(LEFT);
        AtomicInteger taps = new AtomicInteger();

        assertEquals(12, ChatSceneClassifier.advance(() -> stuck, taps::incrementAndGet, 12));
        assertEquals(12, taps.get());
    }

    private static RawImageData frame(String name) throws IOException {
        BufferedImage image;
        try (InputStream stream = ChatSceneClassifierTest.class.getResourceAsStream("/" + name)) {
            image = ImageIO.read(Objects.requireNonNull(stream, "Missing test resource: " + name));
        }
        byte[] pixels = new byte[image.getWidth() * image.getHeight() * 4];
        for (int y = 0, offset = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++, offset += 4) {
                int argb = image.getRGB(x, y);
                pixels[offset] = (byte) (argb >> 16);
                pixels[offset + 1] = (byte) (argb >> 8);
                pixels[offset + 2] = (byte) argb;
                pixels[offset + 3] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(pixels, image.getWidth(), image.getHeight(), 32);
    }
}
