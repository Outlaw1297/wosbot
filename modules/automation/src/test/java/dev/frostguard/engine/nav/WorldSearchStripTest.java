package dev.frostguard.engine.nav;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class WorldSearchStripTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        OpenCvPatternLocator.loadNativeLibrary();
    }

    @Test
    void recognizesOnlyTheTabInsideTheSelectionBrackets() throws IOException {
        byte[] frame = resource("polar-selected-beside-beasts-20261227");
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(frame));

        assertTrue(WorldSearchStrip.isSelected(image, tab(frame, TemplatesEnum.POLAR_TERROR_SEARCH_ICON)));
        ImageSearchResultData beasts = tab(frame, TemplatesEnum.BEAST_SEARCH_ICON);
        assertTrue(beasts.isFound());
        assertFalse(WorldSearchStrip.isSelected(image, beasts));
    }

    @Test
    void recognizesASelectedTabClippedAtTheScreenEdge() throws IOException {
        byte[] frame = resource("selected-tab-clipped-left-20261222");
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(frame));

        assertTrue(WorldSearchStrip.isSelected(image, tab(frame, TemplatesEnum.POLAR_TERROR_SEARCH_ICON)));
    }

    @Test
    void acceptsATabThatIsSelectedAfterTheFirstTap() throws IOException {
        SelectionProbe probe = new SelectionProbe(TemplatesEnum.POLAR_TERROR_SEARCH_ICON);

        assertTrue(WorldSearchStrip.select(probe, probe.locate(probe.frame), "Polar Terror"));
        assertEquals(1, probe.taps);
    }

    @Test
    void tapsOnceMoreAndGivesUpWhenAnotherTabStaysSelected() throws IOException {
        SelectionProbe probe = new SelectionProbe(TemplatesEnum.BEAST_SEARCH_ICON);

        assertFalse(WorldSearchStrip.select(probe, probe.locate(probe.frame), "Beasts"));
        assertEquals(2, probe.taps);
    }

    @Test
    void reportsNoSelectionWithoutBrackets() {
        BufferedImage blank = new BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB);

        assertTrue(WorldSearchStrip.selectedCenterX(blank).isEmpty());
    }

    @Test
    void stripSwipesStayInsideStripWithTimedGestures() {
        HorizontalStripSeeker.Config seek = WorldSearchStrip.SEEK;
        PointData topLeft = seek.stripArea().topLeft();
        PointData bottomRight = seek.stripArea().bottomRight();
        for (PointData point : new PointData[] {seek.leftFrom(), seek.leftTo(), seek.rightFrom(), seek.rightTo()}) {
            assertTrue(point.getX() >= topLeft.getX() && point.getX() <= bottomRight.getX()
                    && point.getY() >= topLeft.getY() && point.getY() <= bottomRight.getY());
        }
        assertEquals(700, seek.durationMs());
        assertEquals(120, seek.leftTo().getX() - seek.leftFrom().getX());
        assertEquals(120, seek.rightFrom().getX() - seek.rightTo().getX());
        assertEquals(2, seek.edgeStableConfirmations());
    }

    @Test
    void retapsTheSearchButtonOnceWhenTheWorldMapStaysVisible() {
        OpenProbe probe = new OpenProbe(2);

        assertTrue(WorldSearchStrip.open(probe));
        assertEquals(2, probe.taps);
    }

    @Test
    void reportsAClosedSearchPanelWhenTheWorldMapNeverLeaves() {
        OpenProbe probe = new OpenProbe(Integer.MAX_VALUE);

        assertFalse(WorldSearchStrip.open(probe));
        assertEquals(2, probe.taps);
    }

    @Test
    void opensTheSearchPanelWithASingleTap() {
        OpenProbe probe = new OpenProbe(1);

        assertTrue(WorldSearchStrip.open(probe));
        assertEquals(1, probe.taps);
    }

    private static final class OpenProbe implements WorldSearchStrip.OpenHost {
        private final int tapsNeeded;
        private int taps;

        private OpenProbe(int tapsNeeded) {
            this.tapsNeeded = tapsNeeded;
        }

        @Override
        public void tapOpenButton() {
            taps++;
        }

        @Override
        public void settle(long millis) {
        }

        @Override
        public boolean mapToggleVisible() {
            return taps < tapsNeeded;
        }

        @Override
        public void info(String message) {
        }
    }

    private static final class SelectionProbe implements WorldSearchStrip.SelectionHost {
        private final byte[] encoded = resource("polar-selected-beside-beasts-20261227");
        private final RawImageData frame = rgbaFrame(ImageIO.read(new ByteArrayInputStream(encoded)));
        private final TemplatesEnum template;
        private int taps;

        private SelectionProbe(TemplatesEnum template) throws IOException {
            this.template = template;
        }

        @Override
        public void tap(ImageSearchResultData tab) {
            taps++;
        }

        @Override
        public void settle(long millis) {
        }

        @Override
        public RawImageData capture() {
            return frame;
        }

        @Override
        public ImageSearchResultData locate(RawImageData ignored) {
            return tab(encoded, template);
        }

        @Override
        public void info(String message) {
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

    private static ImageSearchResultData tab(byte[] frame, TemplatesEnum template) {
        return OpenCvPatternLocator.locatePattern(frame, template,
                WorldSearchStrip.AREA.topLeft(), WorldSearchStrip.AREA.bottomRight(), 90);
    }

    private static byte[] resource(String name) throws IOException {
        try (InputStream stream = WorldSearchStripTest.class.getResourceAsStream("/worldsearch/" + name + ".png")) {
            return Objects.requireNonNull(stream, name).readAllBytes();
        }
    }
}
