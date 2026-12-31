package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.dailies.ChiefOrderRoutine.ChiefOrderType;
import dev.frostguard.vision.ocr.OcrEngine;

class ChiefOrderDetailTitleFrameTest {

    @Test
    void recognizesTheBottomRightBookThatAStrayTapOpens() throws Exception {
        String festivities = title("detail-festivities-20261228.png");
        String dawn = title("detail-dawn-alliance-20261228.png");

        assertTrue(ChiefOrderShelfNames.mentionsFestivities(festivities), festivities);
        assertTrue(ChiefOrderShelfNames.namesOtherOrder(festivities, ChiefOrderType.COMPREHENSIVE_CARE));
        assertTrue(ChiefOrderShelfNames.mentions(dawn, ChiefOrderType.DAWN_ALLIANCE_COMMENDATION), dawn);
        assertTrue(ChiefOrderShelfNames.namesOtherOrder(dawn, ChiefOrderType.COMPREHENSIVE_CARE));
        assertFalse(ChiefOrderShelfNames.namesOtherOrder(dawn, ChiefOrderType.DAWN_ALLIANCE_COMMENDATION));
    }

    @Test
    void acceptsTheRequestedOrderPage() throws Exception {
        String care = title("detail-comprehensive-care-20261227.png");

        assertTrue(ChiefOrderShelfNames.mentions(care, ChiefOrderType.COMPREHENSIVE_CARE), care);
        assertFalse(ChiefOrderShelfNames.namesOtherOrder(care, ChiefOrderType.COMPREHENSIVE_CARE));
    }

    @Test
    void doesNotMistakeTheShelfForADetailPage() throws Exception {
        String shelf = title("shelf-20261227.png");

        assertFalse(ChiefOrderShelfNames.namesAnyOrder(shelf), shelf);
    }

    private static String title(String fixture) throws Exception {
        BufferedImage image;
        try (InputStream in = Objects.requireNonNull(
                ChiefOrderDetailTitleFrameTest.class.getResourceAsStream("/chieforder/" + fixture))) {
            image = ImageIO.read(in);
        }
        int width = image.getWidth();
        int height = image.getHeight();
        byte[] rgba = new byte[width * height * 4];
        int offset = 0;
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int rgb = image.getRGB(x, y);
                rgba[offset++] = (byte) (rgb >> 16);
                rgba[offset++] = (byte) (rgb >> 8);
                rgba[offset++] = (byte) rgb;
                rgba[offset++] = (byte) 0xFF;
            }
        }
        return OcrEngine.recognizeText(RawImageData.capture(rgba, width, height, 32),
                ChiefOrderRoutine.DETAIL_TITLE.topLeft(), ChiefOrderRoutine.DETAIL_TITLE.bottomRight(),
                ChiefOrderRoutine.DETAIL_TITLE_TEXT);
    }
}
