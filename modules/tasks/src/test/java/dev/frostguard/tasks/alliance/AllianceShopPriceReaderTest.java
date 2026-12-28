package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class AllianceShopPriceReaderTest {

    @Test
    void parsesGroupedAndPlainPrices() {
        assertEquals(16_660, AllianceShopPriceReader.parse("16,660"));
        assertEquals(125_000, AllianceShopPriceReader.parse("125000\n"));
        assertEquals(630, AllianceShopPriceReader.parse("630"));
    }

    @Test
    void rejectsMalformedPrices() {
        assertNull(AllianceShopPriceReader.parse(""));
        assertNull(AllianceShopPriceReader.parse("16,66"));
        assertNull(AllianceShopPriceReader.parse(",630"));
        assertNull(AllianceShopPriceReader.parse(null));
    }

    @Test
    void rejectsAReadingThatLostDigits() {
        assertTrue(AllianceShopPriceReader.fitsWidth(16_660, 112));
        assertTrue(AllianceShopPriceReader.fitsWidth(630, 67));
        assertFalse(AllianceShopPriceReader.fitsWidth(660, 112));
        assertFalse(AllianceShopPriceReader.fitsWidth(0, 110));
    }

    @Test
    void acceptsOnlyTwoMatchingPlausibleReadsInARow() {
        List<Integer> reads = Arrays.asList(900, 20_000, null, 20_000, 2_000, 20_000, 20_000);

        assertEquals(20_000, AllianceShopPriceReader.agreed(reads::get, reads.size(), price -> price >= 10_000));
    }

    @Test
    void givesUpWhenNoTwoReadsAgree() {
        List<Integer> reads = Arrays.asList(20_000, 25_000, null, 20_000);

        assertNull(AllianceShopPriceReader.agreed(reads::get, reads.size(), price -> price > 0));
    }
}
