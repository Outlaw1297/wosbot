package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.ImageRegionStability;

/**
 * Two captures of the Deals panel 25 s apart with the strip parked. The tab row
 * is identical; the Journey of Light scene below it animates.
 */
class DealsTabStripStabilityFrameTest {

    private static final String FRAME_A = "/navigation/deals-strip/journey-of-light-animated-a-20261217.png";
    private static final String FRAME_B = "/navigation/deals-strip/journey-of-light-animated-b-20261217.png";
    /** The strip area used before the fix, which reached into the selected page. */
    private static final AreaData STRIP_WITH_PAGE_TOP = AreaData.of(0, 80, 720, 210);
    private static final int ONE_PULL_PX = 120;

    @Test
    void parkedStripReadsAsStableDespiteAnimatedPageBelow() throws IOException {
        RawImageData first = frame(FRAME_A);
        RawImageData second = frame(FRAME_B);

        assertFalse(ImageRegionStability.unchanged(first, second, STRIP_WITH_PAGE_TOP),
                "the fixture must reproduce the animated page that blocked edge detection");
        assertTrue(ImageRegionStability.unchanged(first, second, NavigationHelper.DEALS_TAB_STRIP_AREA));
    }

    @Test
    void stripMovedByOnePullStillReadsAsChanged() throws IOException {
        RawImageData parked = frame(FRAME_A);
        RawImageData pulled = shiftRowsLeft(parked, NavigationHelper.DEALS_TAB_STRIP_AREA, ONE_PULL_PX);

        assertFalse(ImageRegionStability.unchanged(parked, pulled, NavigationHelper.DEALS_TAB_STRIP_AREA));
    }

    private static RawImageData shiftRowsLeft(RawImageData source, AreaData rows, int shift) {
        int width = source.getWidth();
        byte[] pixels = source.getData().clone();
        for (int y = rows.topLeft().getY(); y < rows.bottomRight().getY(); y++) {
            int rowStart = y * width * 4;
            System.arraycopy(source.getData(), rowStart + shift * 4, pixels, rowStart, (width - shift) * 4);
        }
        return RawImageData.capture(pixels, width, source.getHeight(), 32);
    }

    private static RawImageData frame(String path) throws IOException {
        BufferedImage image;
        try (var stream = DealsTabStripStabilityFrameTest.class.getResourceAsStream(path)) {
            image = ImageIO.read(Objects.requireNonNull(stream, "Missing test resource: " + path));
        }
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] pixels = new byte[width * height * 4];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int argb = image.getRGB(x, y);
                int offset = (y * width + x) * 4;
                pixels[offset] = (byte) (argb >> 16);
                pixels[offset + 1] = (byte) (argb >> 8);
                pixels[offset + 2] = (byte) argb;
                pixels[offset + 3] = (byte) (argb >>> 24);
            }
        }
        return RawImageData.capture(pixels, width, height, 32);
    }
}
