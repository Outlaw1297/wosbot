package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.GuideHand;
import dev.frostguard.tasks.lifecycle.ForcedGuideRecovery.Outcome;
import dev.frostguard.tasks.lifecycle.ForcedGuideRecovery.Result;
import dev.frostguard.vision.match.OpenCvPatternLocator;

/** Frames from 30 Dec 2026, when a building guide blocked every profile of one login for hours. */
class ForcedGuideRecoveryTest {

    private static final String HAMMER = "startup/forced-guide-hammer-20261230.png";
    private static final String HAMMER_FAINT = "startup/forced-guide-hammer-faint-hand-20261230.png";
    private static final String ON_PRICE = "startup/forced-guide-hand-on-price-20261227.png";
    private static final String OTHER_HAND = "startup/arena-expedition-def-lineup-hand-20261214.png";
    private static final String NO_HAND = "startup/getting-popular-dialog-20261104.png";

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {HAMMER, HAMMER_FAINT})
    void pointsAtTheHammerBubble(String fixture) throws IOException {
        GuideHand hand = GuideHand.find(frame(fixture)).orElseThrow();

        assertFalse(hand.paid());
        assertInside(hand, 350, 390, 425, 465);
    }

    @Test
    void recognizesAHandOnAPricedButton() throws IOException {
        assertTrue(GuideHand.find(frame(ON_PRICE)).orElseThrow().paid());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            NO_HAND,
            "startup/closeable-offer-overlay-20260821.png",
            "startup/formation-confirmation-20261208.png",
            "startup/resource-download-prompt-20260817.png",
            "startup/story-scene-bill-20261222.png",
            "startup/welcome-back-dialog-20260821.png"})
    void findsNoHandOnOtherStartupScreens(String fixture) throws IOException {
        assertTrue(GuideHand.find(frame(fixture)).isEmpty(), fixture);
    }

    @Test
    void followsTheHandUntilHomeIsFree() throws IOException {
        Script screen = new Script(HAMMER, OTHER_HAND, NO_HAND);
        screen.home = true;

        assertEquals(new Result(Outcome.HOME_WITHOUT_HAND, 2, 0), ForcedGuideRecovery.run(screen));
        assertEquals(2, screen.tapped.size());
    }

    @Test
    void doesNothingWithoutAHand() throws IOException {
        Script screen = new Script(NO_HAND);

        assertEquals(new Result(Outcome.NO_GUIDE, 0, 0), ForcedGuideRecovery.run(screen));
        assertEquals(0, screen.scenesAsked);
    }

    @Test
    void neverTapsAPricedButton() throws IOException {
        Script screen = new Script(HAMMER, ON_PRICE);

        assertEquals(new Result(Outcome.PAID_STEP, 1, 0), ForcedGuideRecovery.run(screen));
        assertEquals(1, screen.tapped.size());
    }

    @Test
    void givesUpWhenTheHandNeverMovesOn() throws IOException {
        Script screen = new Script(HAMMER, HAMMER_FAINT, HAMMER);

        assertEquals(new Result(Outcome.STUCK, 3, 0), ForcedGuideRecovery.run(screen));
    }

    @Test
    void boundsAGuideThatKeepsMoving() throws IOException {
        String[] frames = new String[40];
        for (int i = 0; i < frames.length; i++) {
            frames[i] = i % 2 == 0 ? HAMMER : OTHER_HAND;
        }

        assertEquals(new Result(Outcome.STUCK, ForcedGuideRecovery.MAX_TAPS, 0),
                ForcedGuideRecovery.run(new Script(frames)));
    }

    @Test
    void leavesAPageWithoutAHandWithBack() throws IOException {
        Script screen = new Script(HAMMER, NO_HAND);
        screen.homeAfterBacks = 1;

        assertEquals(new Result(Outcome.HOME_WITHOUT_HAND, 1, 1), ForcedGuideRecovery.run(screen));
    }

    @Test
    void stopsPressingBackOnAPageThatStays() throws IOException {
        assertEquals(new Result(Outcome.STUCK, 1, ForcedGuideRecovery.MAX_BACKS),
                ForcedGuideRecovery.run(new Script(HAMMER, NO_HAND)));
    }

    @Test
    void advancesAStorySceneBetweenSteps() throws IOException {
        Script screen = new Script(HAMMER, NO_HAND, OTHER_HAND, NO_HAND);
        screen.scenes = 1;
        screen.home = true;

        assertEquals(new Result(Outcome.HOME_WITHOUT_HAND, 2, 0), ForcedGuideRecovery.run(screen));
    }

    private static void assertInside(GuideHand hand, int left, int top, int right, int bottom) {
        PointData first = hand.target().topLeft();
        PointData last = hand.target().bottomRight();
        assertTrue(first.getX() >= left && first.getY() >= top && last.getX() <= right && last.getY() <= bottom,
                () -> hand.target().toString());
    }

    private static RawImageData frame(String name) throws IOException {
        BufferedImage image;
        try (InputStream stream = ForcedGuideRecoveryTest.class.getResourceAsStream("/" + name)) {
            image = ImageIO.read(Objects.requireNonNull(stream, name));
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

    /** Plays the frames in order and repeats the last one. */
    private static final class Script implements ForcedGuideRecovery.Screen {
        private final Deque<RawImageData> frames = new ArrayDeque<>();
        private final List<GuideHand> tapped = new ArrayList<>();
        private boolean home;
        private int homeAfterBacks = Integer.MAX_VALUE;
        private int backs;
        private int scenes;
        private int scenesAsked;

        Script(String... names) throws IOException {
            for (String name : Arrays.asList(names)) {
                frames.add(frame(name));
            }
        }

        @Override
        public RawImageData capture() {
            return frames.size() > 1 ? frames.poll() : frames.peek();
        }

        @Override
        public boolean homeVisible() {
            return home || backs >= homeAfterBacks;
        }

        @Override
        public boolean advanceScene() {
            scenesAsked++;
            return scenes-- > 0;
        }

        @Override
        public void tap(GuideHand hand, RawImageData frame) {
            assertFalse(hand.paid());
            tapped.add(hand);
        }

        @Override
        public void back() {
            backs++;
        }

        @Override
        public void settle() {
        }
    }
}
