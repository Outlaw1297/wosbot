package dev.frostguard.tasks.economy;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.util.Objects;

import javax.imageio.ImageIO;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.vision.match.OpenCvPatternLocator;

class BankLockedDepositTest {

    @Test
    void recognizesTheLockedOneDayDeposit() throws IOException {
        assertTrue(BankLockedDeposit.isLocked(frame("/bank/bank-one-day-locked-20261228.png")));
    }

    @Test
    void ignoresOtherDealsPagesAndLabels() throws IOException {
        assertFalse(BankLockedDeposit.isLocked(frame("/bank/deals-carousel-bank-visible-20260817.png")));
        assertFalse(BankLockedDeposit.isLocked(frame("/bank/deals-carousel-before-bank-20260817.png")));
        assertFalse(BankLockedDeposit.isLocked(null));
        assertFalse(BankLockedDeposit.isUnlockLabel("Deposit"));
        assertFalse(BankLockedDeposit.isUnlockLabel("Withdraw"));
    }

    @Test
    void acceptsAnUnlockLabelWhoseLWasMisread() {
        assertTrue(BankLockedDeposit.isUnlockLabel("Unlock"));
        assertTrue(BankLockedDeposit.isUnlockLabel("Uniock"));
        assertTrue(BankLockedDeposit.isUnlockLabel("Un1ock"));
        assertFalse(BankLockedDeposit.isUnlockLabel("Lock"));
        assertFalse(BankLockedDeposit.isUnlockLabel("Unock"));
    }

    @Test
    void fallsBackToTheSevenDayDepositOnTheLockedFrame() throws IOException {
        try {
            OpenCvPatternLocator.loadNativeLibrary();
        } catch (UnsatisfiedLinkError ignored) {
            // Another saved-frame test may already have loaded OpenCV in this JVM.
        }
        RawImageData frame = frame("/bank/bank-one-day-locked-20261228.png");
        BankRoutine.DepositConfig locked = BankRoutine.DepositConfig.ONE_DAY;
        BankRoutine.DepositConfig fallback = BankRoutine.DepositConfig.fromDuration(BankLockedDeposit.FALLBACK_DAYS);

        assertEquals(BankRoutine.DepositConfig.SEVEN_DAY, fallback);
        assertFalse(deposit(frame, locked).isFound());
        ImageSearchResultData found = deposit(frame, fallback);
        assertTrue(found.isFound(), () -> "score=" + found.getMatchScore());
        assertTrue(found.getPoint().getX() > 380, () -> "found at " + found.getPoint());
    }

    private static ImageSearchResultData deposit(RawImageData frame, BankRoutine.DepositConfig config) {
        return OpenCvPatternLocator.locatePattern(frame, TemplatesEnum.EVENTS_DEALS_BANK_DEPOSIT.getTemplate(),
                config.searchMin, config.searchMax, 90);
    }

    private static RawImageData frame(String path) throws IOException {
        try (InputStream stream = BankLockedDepositTest.class.getResourceAsStream(path)) {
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
