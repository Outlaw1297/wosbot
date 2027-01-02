package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;

class BankDepositAmountFrameTest {

    @Test
    void findsTheMaxArrowOnTheDepositDialog() throws IOException {
        RawImageData frame = frame("/bank/bank-deposit-min-amount-20270101.png");
        List<PointData> buttons = BankDepositAmount.amountRowButtons(
                ImageIO.read(Objects.requireNonNull(
                        BankDepositAmountFrameTest.class.getResourceAsStream(
                                "/bank/bank-deposit-min-amount-20270101.png"))));
        PointData max = BankDepositAmount.maxButton(frame).orElseThrow();

        assertTrue(buttons.size() >= 3, buttons.toString());
        assertEquals(buttons.get(buttons.size() - 1).getX(), max.getX());
        assertTrue(max.getX() > 580, max.toString());
        assertTrue(max.getY() > 740 && max.getY() < 810, max.toString());
    }

    private static RawImageData frame(String path) throws IOException {
        try (InputStream stream = BankDepositAmountFrameTest.class.getResourceAsStream(path)) {
            BufferedImage image = ImageIO.read(Objects.requireNonNull(stream, path));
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
}
