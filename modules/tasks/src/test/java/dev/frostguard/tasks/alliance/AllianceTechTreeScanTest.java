package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.vision.ocr.OcrEngine;

class AllianceTechTreeScanTest {

    @Test
    void recognizesTheTechScreenTitle() throws Exception {
        assertTrue(AllianceTechTreeScan.isTechTitle(title("tech-battle-top-20261222")));
        assertFalse(AllianceTechTreeScan.isTechTitle(title("tech-hub-not-opened-20261227")));
    }

    @Test
    void walksFromTheTopToTheBottomWithTimedDrags() throws Exception {
        TreeHost host = new TreeHost(2, 4, -1);

        AllianceTechTreeScan.Result result = AllianceTechTreeScan.scan(host, "Battle");

        assertFalse(result.recommendation().isFound());
        assertTrue(result.complete());
        assertEquals(List.of(0, 1, 2, 3, 4), host.viewed);
        assertTrue(host.durations.stream().allMatch(duration -> duration == AllianceTechTreeScan.DRAG_MS));
    }

    @Test
    void findsARecommendationBelowTheOpenedViewport() throws Exception {
        TreeHost host = new TreeHost(0, 4, 3);

        AllianceTechTreeScan.Result result = AllianceTechTreeScan.scan(host, "Growth");

        assertTrue(result.recommendation().isFound());
        assertTrue(result.complete());
    }

    @Test
    void retriesAnIgnoredDragInTheOtherColumn() throws Exception {
        TreeHost host = new TreeHost(0, 2, -1);
        host.ignoredColumn = AllianceTechTreeScan.DRAG_COLUMNS[0];

        AllianceTechTreeScan.Result result = AllianceTechTreeScan.scan(host, "Territory");

        assertTrue(result.complete());
        assertEquals(List.of(0, 1, 2), host.viewed);
    }

    @Test
    void reportsAnIncompleteScanWhenTheBottomIsNeverReached() throws Exception {
        TreeHost host = new TreeHost(0, 100, -1);

        AllianceTechTreeScan.Result result = AllianceTechTreeScan.scan(host, "Battle");

        assertFalse(result.recommendation().isFound());
        assertFalse(result.complete());
    }

    private static String title(String name) throws Exception {
        return OcrEngine.recognizeText(rgbaFrame(image(name)), AllianceTechTreeScan.TITLE.topLeft(),
                AllianceTechTreeScan.TITLE.bottomRight(), LeftMenuTextSettings.WHITE_SETTINGS);
    }

    private static BufferedImage image(String name) throws IOException {
        try (InputStream stream = AllianceTechTreeScanTest.class.getResourceAsStream("/alliance/" + name + ".png")) {
            return ImageIO.read(Objects.requireNonNull(stream, name));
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

    private static final class TreeHost implements AllianceTechTreeScan.Host {
        private final RawImageData base = rgbaFrame(image("tech-battle-top-20261222"));
        private final int bottom;
        private final int recommendation;
        private final List<Integer> viewed = new ArrayList<>();
        private final List<Integer> durations = new ArrayList<>();
        private int position;
        private int ignoredColumn = -1;

        private TreeHost(int position, int bottom, int recommendation) throws IOException {
            this.position = position;
            this.bottom = bottom;
            this.recommendation = recommendation;
        }

        @Override
        public RawImageData capture() {
            byte[] pixels = base.getData().clone();
            int start = AllianceTechTreeScan.TREE.topLeft().getY() * 720 * 4;
            int rows = AllianceTechTreeScan.TREE.bottomRight().getY() - AllianceTechTreeScan.TREE.topLeft().getY();
            for (int row = 0; row < rows; row++) {
                int source = start + ((row + position * 97) % rows) * 720 * 4;
                System.arraycopy(base.getData(), source, pixels, start + row * 720 * 4, 720 * 4);
            }
            return RawImageData.capture(pixels, 720, 1280, 32);
        }

        @Override
        public void swipe(PointData from, PointData to, int durationMs) {
            durations.add(durationMs);
            if (from.getX() == ignoredColumn) {
                return;
            }
            position = Math.max(0, Math.min(bottom, position + (to.getY() < from.getY() ? 1 : -1)));
        }

        @Override
        public void settle(long millis) {
        }

        @Override
        public ImageSearchResultData findRecommendation() {
            viewed.add(position);
            return position == recommendation
                    ? ImageSearchResultData.hit(360, 600, 95, 30, 30) : ImageSearchResultData.miss();
        }

        @Override
        public void debug(String message) {
        }
    }
}
