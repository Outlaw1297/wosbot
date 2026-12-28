package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.AllianceShopItemEnum;

class AllianceShopPurchaseQuantityTest {

    @Test
    void quantityOneStaysOneWhenStockIsLarger() {
        assertEquals(1, AllianceShopRoutine.computeBuyQtyFlow(100, 90, 10, 8));
    }

    @Test
    void quantityIsBoundedByValidatedStockAndReserve() {
        assertEquals(3, AllianceShopRoutine.computeBuyQtyFlow(150, 100, 10, 3));
        assertEquals(0, AllianceShopRoutine.computeBuyQtyFlow(100, 100, 10, 8));
    }

    @Test
    void confirmsAPurchaseOnlyWhenTheRereadBalanceMatches() {
        assertTrue(AllianceShopRoutine.coinsConfirmPurchase(90, 90));
        assertFalse(AllianceShopRoutine.coinsConfirmPurchase(100, 90));
        assertFalse(AllianceShopRoutine.coinsConfirmPurchase(null, 90));
    }

    @Test
    void rejectsAPriceReadFarBelowAnyDiscountTheShopOffers() {
        int petChest = AllianceShopItemEnum.PET_CHEST.getBasePrice();

        assertFalse(AllianceShopRoutine.isPlausiblePrice(petChest, 900));
        assertFalse(AllianceShopRoutine.isPlausiblePrice(petChest, 0));
        assertTrue(AllianceShopRoutine.isPlausiblePrice(petChest, 20_000));
        assertTrue(AllianceShopRoutine.isPlausiblePrice(petChest, 15_000));
        assertTrue(AllianceShopRoutine.isPlausiblePrice(petChest, 100_000));
    }

    @Test
    void basePricesReproduceTheDiscountBadgesSeenOnLiveCards() {
        // Card price and badge pairs from two characters' shops on 2026-12-16.
        assertBadge(AllianceShopItemEnum.SCENE_FRAGMENTS, 16_000, 80);
        assertBadge(AllianceShopItemEnum.SCENE_FRAGMENTS, 12_000, 85);
        assertBadge(AllianceShopItemEnum.MYTHIC_HERO_SHARDS, 91_660, 45);
        assertBadge(AllianceShopItemEnum.MYTHIC_HERO_SHARDS, 83_330, 50);
        assertBadge(AllianceShopItemEnum.PET_FOOD, 16_660, 75);
        assertBadge(AllianceShopItemEnum.PET_FOOD, 13_330, 80);
        assertBadge(AllianceShopItemEnum.PET_CHEST, 25_000, 75);
        assertBadge(AllianceShopItemEnum.PET_CHEST, 20_000, 80);
        assertBadge(AllianceShopItemEnum.TRANSFER_PASS, 125_000, 75);
        assertBadge(AllianceShopItemEnum.TRANSFER_PASS, 100_000, 80);
        assertBadge(AllianceShopItemEnum.VIP_XP_100, 1_660, 75);
        assertBadge(AllianceShopItemEnum.VIP_XP_10, 130, 80);
        assertBadge(AllianceShopItemEnum.ADVANCED_TELEPORT, 65_000, 50);
        assertBadge(AllianceShopItemEnum.ADVANCED_TELEPORT, 71_500, 45);
        assertBadge(AllianceShopItemEnum.TERRITORY_TELEPORT, 63_650, 5);
        assertBadge(AllianceShopItemEnum.TERRITORY_TELEPORT, 16_660, 75);
        assertBadge(AllianceShopItemEnum.TERRITORY_TELEPORT, 36_660, 45);
    }

    private static void assertBadge(AllianceShopItemEnum item, int price, int badgePercent) {
        double discount = 100.0 * (item.getBasePrice() - price) / item.getBasePrice();
        assertEquals(badgePercent, discount, 1.0, item + " at " + price);
        assertTrue(AllianceShopRoutine.isPlausiblePrice(item.getBasePrice(), price), item + " at " + price);
    }
}
