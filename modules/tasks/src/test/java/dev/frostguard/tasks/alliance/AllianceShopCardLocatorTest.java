package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.configs.AllianceShopItemEnum;
import java.util.List;
import org.junit.jupiter.api.Test;

class AllianceShopCardLocatorTest {

    @Test
    void preferredHintsOnlyCoverWeeklySlotsSeenOnLiveFrames() {
        assertEquals(1, AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.SCENE_FRAGMENTS));
        assertEquals(2, AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.MYTHIC_HERO_SHARDS));
        assertEquals(3, AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.PET_FOOD));
        assertEquals(4, AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.PET_CHEST));
        assertEquals(5, AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.TRANSFER_PASS));
        assertNull(AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.ADVANCED_TELEPORT));
        assertNull(AllianceShopCardLocator.preferredCardHint(AllianceShopItemEnum.VIP_XP_10));
    }

    @Test
    void cardSearchOrderPutsHintFirstThenScansRemainingSlots() {
        assertEquals(List.of(4, 1, 2, 3, 5, 6, 7, 8, 9),
                AllianceShopCardLocator.cardSearchOrder(4, 9));
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9),
                AllianceShopCardLocator.cardSearchOrder(null, 9));
        assertEquals(List.of(1, 2, 3, 4, 5, 6, 7, 8, 9),
                AllianceShopCardLocator.cardSearchOrder(0, 9));
    }

    @Test
    void hundredLabelWinsBecauseTheTenLabelMatchesInsideIt() {
        assertEquals(100, AllianceShopCardLocator.vipDenominationFromLabels(true, true));
        assertEquals(100, AllianceShopCardLocator.vipDenominationFromLabels(true, false));
        assertEquals(10, AllianceShopCardLocator.vipDenominationFromLabels(false, true));
        assertNull(AllianceShopCardLocator.vipDenominationFromLabels(false, false));
    }

    @Test
    void vipDenominationRequiresExactPackSize() {
        assertTrue(AllianceShopCardLocator.requiresVipDenomination(AllianceShopItemEnum.VIP_XP_10));
        assertTrue(AllianceShopCardLocator.requiresVipDenomination(AllianceShopItemEnum.VIP_XP_100));
        assertFalse(AllianceShopCardLocator.requiresVipDenomination(AllianceShopItemEnum.TRANSFER_PASS));

        assertTrue(AllianceShopCardLocator.vipDenominationMatches(10, AllianceShopItemEnum.VIP_XP_10));
        assertFalse(AllianceShopCardLocator.vipDenominationMatches(100, AllianceShopItemEnum.VIP_XP_10));
        assertFalse(AllianceShopCardLocator.vipDenominationMatches(1, AllianceShopItemEnum.VIP_XP_10));
        assertFalse(AllianceShopCardLocator.vipDenominationMatches(null, AllianceShopItemEnum.VIP_XP_10));

        assertTrue(AllianceShopCardLocator.vipDenominationMatches(100, AllianceShopItemEnum.VIP_XP_100));
        assertFalse(AllianceShopCardLocator.vipDenominationMatches(10, AllianceShopItemEnum.VIP_XP_100));
        assertFalse(AllianceShopCardLocator.vipDenominationMatches(110, AllianceShopItemEnum.VIP_XP_100));
    }
}
