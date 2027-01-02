package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;

class VipRemainingFrameTest {

    private static final OcrSettingsData TIME_OCR = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789d:")
            .build();

    @Test
    void readsTheDayAndClockVipTimer() throws Exception {
        String text = OcrEngine.recognizeText(
                frame("vip-page-remaining-20270101.png"),
                new PointData(250, 1160),
                new PointData(480, 1220),
                TIME_OCR);
        assertTrue(GameTimeUtils.isAcceptedFormat(text), text);
        Duration remaining = GameTimeUtils.parseDuration(text);
        assertEquals(114, remaining.toDays(), text);
        assertTrue(remaining.toHoursPart() >= 14 && remaining.toHoursPart() <= 16, text);
    }

    @Test
    void findsTheThirtyDayBuyOnObtainMore() throws Exception {
        RawImageData raw = frame("vip-obtain-more-20270101.png");
        BufferedImage image = ImageConverter.toBufferedImage(raw);
        assertEquals(3, VipObtainMore.buyButtons(image).size(), VipObtainMore.buyButtons(image).toString());
        PointData buy = VipObtainMore.thirtyDayBuy(image).orElseThrow();
        assertTrue(buy.getY() >= 780 && buy.getY() <= 840, buy.toString());
        assertTrue(buy.getX() >= 540 && buy.getX() <= 630, buy.toString());

        String title = OcrEngine.recognizeText(
                raw,
                VipObtainMore.TITLE.topLeft(),
                VipObtainMore.TITLE.bottomRight(),
                OcrSettingsData.forTextBlock());
        String body = OcrEngine.recognizeText(
                raw,
                VipObtainMore.BODY.topLeft(),
                VipObtainMore.BODY.bottomRight(),
                OcrSettingsData.forTextBlock());
        assertTrue(VipObtainMore.mentionsObtainMore(title + " " + body), title + " " + body);
    }

    @Test
    void purchaseConfirmReadsSpendTextAndFindsTheGemButton() throws Exception {
        RawImageData raw = frame("vip-purchase-confirm-20270101.png");
        BufferedImage image = ImageConverter.toBufferedImage(raw);

        String missedBand = OcrEngine.recognizeText(
                raw,
                new PointData(180, 700),
                new PointData(540, 860),
                OcrSettingsData.forTextBlock());
        assertFalse(
                missedBand.toLowerCase().contains("purchase") || missedBand.toLowerCase().contains("confirm"),
                missedBand);

        String title = OcrEngine.recognizeText(
                raw,
                VipPurchaseConfirm.TITLE.topLeft(),
                VipPurchaseConfirm.TITLE.bottomRight(),
                OcrSettingsData.forTextBlock());
        String body = OcrEngine.recognizeText(
                raw,
                VipPurchaseConfirm.BODY.topLeft(),
                VipPurchaseConfirm.BODY.bottomRight(),
                OcrSettingsData.forTextBlock());
        assertTrue(VipPurchaseConfirm.mentionsConfirm(title + " " + body), title + " " + body);

        PointData tap = VipPurchaseConfirm.confirmTap(image).orElseThrow();
        assertTrue(tap.getX() >= 320 && tap.getX() <= 400, tap.toString());
        assertTrue(tap.getY() >= 760 && tap.getY() <= 830, tap.toString());
    }

    private static RawImageData frame(String name) throws Exception {
        BufferedImage image = ImageIO.read(Objects.requireNonNull(
                VipRemainingFrameTest.class.getResourceAsStream("/vip/" + name), name));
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
