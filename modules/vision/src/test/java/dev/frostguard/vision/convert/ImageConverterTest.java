package dev.frostguard.vision.convert;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ImageConverterTest {

    @Test
    void convertsRgbaWithoutSwappingChannels() {
        RawImageData capture = RawImageData.capture(new byte[] {
                (byte) 0x12, (byte) 0x34, (byte) 0x56, (byte) 0x78
        }, 1, 1, 4);

        BufferedImage image = ImageConverter.toBufferedImage(capture);

        assertEquals(0x123456, image.getRGB(0, 0) & 0xFFFFFF);
    }

    @Test
    void convertsLittleEndianRgb565Pixels() {
        RawImageData capture = RawImageData.capture(new byte[] {
                0x00, (byte) 0xF8,
                (byte) 0xE0, 0x07,
                0x1F, 0x00
        }, 3, 1, 2);

        BufferedImage image = ImageConverter.toBufferedImage(capture);

        assertEquals(0xF80000, image.getRGB(0, 0) & 0xFFFFFF);
        assertEquals(0x00FC00, image.getRGB(1, 0) & 0xFFFFFF);
        assertEquals(0x0000F8, image.getRGB(2, 0) & 0xFFFFFF);
    }

    @Test
    void enlargesOnlyTheGivenArea() {
        BufferedImage image = new BufferedImage(20, 20, BufferedImage.TYPE_INT_RGB);
        for (int x = 5; x < 15; x++) {
            for (int y = 5; y < 11; y++) {
                image.setRGB(x, y, x < 10 ? 0x123456 : 0xFEDCBA);
            }
        }

        RawImageData enlarged = ImageConverter.enlarge(image, AreaData.of(5, 5, 15, 11), 4);

        assertEquals(40, enlarged.getWidth());
        assertEquals(24, enlarged.getHeight());
        BufferedImage result = ImageConverter.toBufferedImage(enlarged);
        assertEquals(0x123456, result.getRGB(0, 0) & 0xFFFFFF);
        assertEquals(0xFEDCBA, result.getRGB(39, 23) & 0xFFFFFF);
    }
}
