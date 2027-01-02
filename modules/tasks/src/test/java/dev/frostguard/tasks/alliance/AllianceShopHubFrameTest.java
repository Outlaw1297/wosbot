package dev.frostguard.tasks.alliance;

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

class AllianceShopHubFrameTest {

    @BeforeAll
    static void loadOpenCv() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Already loaded in this JVM.
        }
    }

    @Test
    void hubStillShowsTheShopTileWhenTheShopDidNotOpen() throws IOException {
        ImageSearchResultData hit = findShopTile(frame("/alliance/hub-shop-unopened-20261231.png"));

        assertTrue(hit.isFound(), () -> "Hub Shop tile score " + hit.getMatchPercentage());
    }

    @Test
    void openedShopDoesNotKeepTheHubShopTile() throws IOException {
        ImageSearchResultData hit = findShopTile(frame("/alliance/shop-week-expert-20261216.png"));

        assertFalse(hit.isFound(), () -> "Opened shop still matched the hub Shop tile at "
                + hit.getMatchPercentage());
    }

    private static ImageSearchResultData findShopTile(RawImageData frame) {
        return OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.ALLIANCE_SHOP_BUTTON.getTemplate(),
                new PointData(0, 0),
                new PointData(frame.getWidth(), frame.getHeight()),
                90);
    }

    private static RawImageData frame(String path) throws IOException {
        byte[] png;
        try (InputStream stream = AllianceShopHubFrameTest.class.getResourceAsStream(path)) {
            png = Objects.requireNonNull(stream, "Missing test fixture: " + path).readAllBytes();
        }
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(png));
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
