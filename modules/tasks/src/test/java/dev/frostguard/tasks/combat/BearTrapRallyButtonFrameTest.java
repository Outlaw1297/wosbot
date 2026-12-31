package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BearTrapRallyButtonFrameTest {

    private static final String POPUP = "trap-popup-rally-20261230.png";
    private static final String WAR_DETAIL = "war-detail-rally-label-20261229.png";
    private static final int POPUP_BUTTON_X = 464;
    private static final int POPUP_BUTTON_Y = 1029;
    private static final int WAR_LABEL_Y = 111;

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another frame test may already have loaded OpenCV in this JVM.
        }
    }

    @Test
    void findsTheRallyButtonLowOnTheTrapPopup() throws IOException {
        assertButtonAt(POPUP_BUTTON_Y, search(frame(POPUP)));
    }

    @Test
    void findsTheRallyButtonAtEveryHeightSeenInLiveLogs() throws IOException {
        for (int y : new int[] {467, 706, 1068}) {
            assertButtonAt(y, search(moved(frame(POPUP), 360, 990, 200, 80, y - POPUP_BUTTON_Y)));
        }
    }

    @Test
    void ignoresTheRallyLabelOfTheWarScreen() throws IOException {
        byte[] war = frame(WAR_DETAIL);
        ImageSearchResultData anywhere = OpenCvPatternLocator.locatePattern(war, TemplatesEnum.BEAR_RALLY_BUTTON,
                new PointData(0, 0), new PointData(720, 1280), BearTrapRoutine.RALLY_BUTTON_SEARCH.getThreshold());
        assertTrue(anywhere.isFound(), "The fixture should still reproduce the false match: " + anywhere);

        ImageSearchResultData result = search(war);
        assertFalse(result.isFound(), "The War label is not a Rally button: " + result);
    }

    @Test
    void ignoresTheRallyLabelWhenTheWarListIsScrolled() throws IOException {
        for (int y : new int[] {185, 620, 1033}) {
            ImageSearchResultData result = search(moved(frame(WAR_DETAIL), 0, 80, 720, 60, y - WAR_LABEL_Y));
            assertFalse(result.isFound(), "The War label at y=" + y + " is not a Rally button: " + result);
        }
    }

    private static void assertButtonAt(int y, ImageSearchResultData result) {
        assertTrue(result.isFound(), "Rally should be detected at y=" + y + ": " + result);
        assertEquals(POPUP_BUTTON_X, result.getPoint().getX(), 3);
        assertEquals(y, result.getPoint().getY(), 3);
    }

    private static ImageSearchResultData search(byte[] frame) {
        SearchConfig config = BearTrapRoutine.RALLY_BUTTON_SEARCH;
        AreaData area = config.getArea();
        return OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.BEAR_RALLY_BUTTON,
                area.topLeft(), area.bottomRight(), config.getThreshold());
    }

    /** No frame of these heights was saved, so the saved pixels are moved to where the logs put them. */
    private static byte[] moved(byte[] frame, int x, int y, int width, int height, int dy) throws IOException {
        BufferedImage source = ImageIO.read(new ByteArrayInputStream(frame));
        BufferedImage target = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
        target.setRGB(x, y + dy, width, height, source.getRGB(x, y, width, height, null, 0, width), 0, width);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        ImageIO.write(target, "png", bytes);
        return bytes.toByteArray();
    }

    private static byte[] frame(String name) throws IOException {
        try (InputStream stream = BearTrapRallyButtonFrameTest.class.getResourceAsStream("/events/bearhunt/" + name)) {
            return Objects.requireNonNull(stream, name).readAllBytes();
        }
    }
}
