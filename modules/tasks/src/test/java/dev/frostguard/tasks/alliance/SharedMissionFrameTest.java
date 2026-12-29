package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrEngine;

/** Redacted frames of the shared board from 2026-12-26. */
class SharedMissionFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    /** The end of the board has five open tasks; the sixth slot is taken by a member. */
    @ParameterizedTest
    @CsvSource({"board-top, 3", "board-scrolled, 6", "board-end, 5", "board-end-refreshed, 4"})
    void findsOnlyOpenSharedTasksWithTheirWholeIcon(String frame, int expected) throws Exception {
        assertEquals(expected, cards(frame).size(), () -> frame);
        assertTrue(find(frame, TemplatesEnum.ALLIANCE_MOBILIZATION_TAB, SharedMissionRefreshRoutine.EVENT_TABS));
    }

    @ParameterizedTest
    @CsvSource({
            "gems, GEMS", "gathering, GATHERING", "beasts, BEASTS", "polar-terror, POLAR_TERROR",
            "research-speedups, SPEEDUPS", "training-speedups, SPEEDUPS", "chief-gear, CHIEF_GEAR_AND_CHARMS",
            "hero-gear, HERO_GEAR", "hero-shards, HERO_SHARDS", "purchase, PURCHASES"
    })
    void readsTheGroupFromTheOpenedTask(String frame, SharedMissionGroup expected) throws Exception {
        String text = text(frame, SharedMissionRefreshRoutine.DESCRIPTION);

        assertEquals(Optional.of(expected), SharedMissionGroup.of(text), () -> "Read: " + text);
        assertTrue(find(frame, TemplatesEnum.AM_OPEN_MISSION_TITLE, SharedMissionRefreshRoutine.POPUP));
        assertTrue(find(frame, TemplatesEnum.AM_OPEN_MISSION_REFRESH, SharedMissionRefreshRoutine.POPUP));
        assertFalse(SharedMissionRefreshRoutine.isFreeRejection(
                text(frame, SharedMissionRefreshRoutine.REJECTION_TEXT)));
    }

    @ParameterizedTest
    @CsvSource({
            "below-r4, true, false, true",
            "taken, true, false, false",
            "personal, false, true, true",
            "rejection-prompt, false, false, false"
    })
    void tellsTheOtherPopupsApart(String frame, boolean title, boolean refresh, boolean accept) throws Exception {
        AreaData popup = SharedMissionRefreshRoutine.POPUP;
        assertEquals(title, find(frame, TemplatesEnum.AM_OPEN_MISSION_TITLE, popup));
        assertEquals(refresh, find(frame, TemplatesEnum.AM_OPEN_MISSION_REFRESH, popup));
        assertEquals(accept, find(frame, TemplatesEnum.AM_OPEN_MISSION_ACCEPT, popup));
    }

    @Test
    void acceptsOnlyTheFreeRejectionPrompt() throws Exception {
        assertTrue(find("rejection-prompt", TemplatesEnum.AM_REJECT_REFRESH, SharedMissionRefreshRoutine.POPUP));
        assertTrue(SharedMissionRefreshRoutine.isFreeRejection(
                text("rejection-prompt", SharedMissionRefreshRoutine.REJECTION_TEXT)));
        assertFalse(SharedMissionRefreshRoutine.isFreeRejection("Reject this mission for 500 Gems?"));
        assertFalse(SharedMissionRefreshRoutine.isFreeRejection("Reject this mission, and a new one will appear"));
        assertFalse(SharedMissionRefreshRoutine.isFreeRejection(
                "Reject this mission, and a new one will appear after 30mins for 500 Gem(s)"));
        assertFalse(SharedMissionRefreshRoutine.isFreeRejection(null));
    }

    /** Columns 1 to 3 of rows 2 to 5: polar, research, beasts, gear, gathering, training, and so on. */
    @Test
    void recognisesAKeptIconButNeverMistakesAnotherOneForIt() throws Exception {
        List<int[]> scrolled = icons("board-scrolled");
        List<int[]> end = icons("board-end");
        List<int[]> refreshed = icons("board-end-refreshed");

        assertTrue(SharedMissionRefreshRoutine.isSameIcon(end.get(0), refreshed.get(0)));
        for (List<int[]> board : List.of(scrolled, end)) {
            for (int first = 0; first < board.size(); first++) {
                for (int second = first + 1; second < board.size(); second++) {
                    double difference = SharedMissionRefreshRoutine.difference(board.get(first), board.get(second));
                    assertFalse(SharedMissionRefreshRoutine.isSameIcon(board.get(first), board.get(second)),
                            "Slots " + first + " and " + second + " differ by " + difference);
                }
            }
        }
    }

    private static List<PointData> cards(String frame) throws IOException {
        AreaData board = SharedMissionRefreshRoutine.BOARD;
        return SharedMissionRefreshRoutine.sharedCards(OpenCvPatternLocator.locateAllPatterns(resource(frame),
                TemplatesEnum.AM_CARD_POINTS.resourcePath(), board.topLeft(), board.bottomRight(),
                SharedMissionRefreshRoutine.MATCH_THRESHOLD, 9));
    }

    private static List<int[]> icons(String frame) throws IOException {
        BufferedImage screen = image(frame);
        return cards(frame).stream()
                .map(card -> SharedMissionRefreshRoutine.fingerprint(screen, SharedMissionRefreshRoutine.iconArea(card)))
                .toList();
    }

    private static boolean find(String frame, TemplatesEnum template, AreaData area) throws IOException {
        return OpenCvPatternLocator.locatePattern(resource(frame), template, area.topLeft(), area.bottomRight(),
                SharedMissionRefreshRoutine.MATCH_THRESHOLD).isFound();
    }

    private static String text(String frame, AreaData area) throws Exception {
        return OcrEngine.recognizeText(rgbaFrame(image(frame)), area.topLeft(), area.bottomRight(),
                SharedMissionRefreshRoutine.TEXT);
    }

    private static BufferedImage image(String frame) throws IOException {
        return ImageIO.read(new ByteArrayInputStream(resource(frame)));
    }

    private static byte[] resource(String frame) throws IOException {
        String path = "/alliance/shared-mobilization/" + frame + ".png";
        try (InputStream stream = SharedMissionFrameTest.class.getResourceAsStream(path)) {
            return Objects.requireNonNull(stream, "Missing " + path).readAllBytes();
        }
    }

    private static RawImageData rgbaFrame(BufferedImage image) {
        byte[] rgba = new byte[image.getWidth() * image.getHeight() * 4];
        int offset = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) ((rgb >> 16) & 0xFF);
                rgba[offset++] = (byte) ((rgb >> 8) & 0xFF);
                rgba[offset++] = (byte) (rgb & 0xFF);
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return RawImageData.capture(rgba, image.getWidth(), image.getHeight(), 32);
    }
}
