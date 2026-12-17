package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HealChiefOrderGuardTest {

    @Test
    void detectsChiefOrderHeader() {
        assertTrue(HealTroopsRoutine.isChiefOrderHeaderText("Chief Order"));
        assertTrue(HealTroopsRoutine.isChiefOrderHeaderText("  CHIEF ORDER  "));
    }

    @Test
    void detectsOrderDetailPagesThatDoNotShowChiefOrderHeader() {
        assertTrue(HealTroopsRoutine.isChiefOrderDetailText(
                "Chief Order Effect: Gives 5 days' worth of resources. On cooldown: 14:51:59"));
        assertTrue(HealTroopsRoutine.isChiefOrderDetailText(
                "Rush Job On cooldown: 14:51:59"));
        assertFalse(HealTroopsRoutine.isChiefOrderDetailText("Infirmary Level 30 Heal Upgrade"));
        assertFalse(HealTroopsRoutine.isChiefOrderDetailText("On cooldown only"));
    }

    @Test
    void rejectsOtherHeaders() {
        assertFalse(HealTroopsRoutine.isChiefOrderHeaderText("Events"));
        assertFalse(HealTroopsRoutine.isChiefOrderHeaderText("Infirmary"));
        assertFalse(HealTroopsRoutine.isChiefOrderHeaderText(""));
        assertFalse(HealTroopsRoutine.isChiefOrderHeaderText(null));
    }

    @Test
    void detectsChiefOrderShelfNameplates() {
        assertTrue(HealTroopsRoutine.isChiefOrderShelfCaption("Comprehensive Care"));
        assertTrue(HealTroopsRoutine.isChiefOrderShelfCaption("Rush Job"));
        assertTrue(HealTroopsRoutine.isChiefOrderShelfCaption("On cooldown 05:16 Urgent Mobilization"));
        assertFalse(HealTroopsRoutine.isChiefOrderShelfCaption("Infirmary"));
        assertFalse(HealTroopsRoutine.isChiefOrderShelfCaption("Heal"));
        assertFalse(HealTroopsRoutine.isChiefOrderShelfCaption("Details"));
        assertFalse(HealTroopsRoutine.isChiefOrderShelfCaption(""));
    }

    @Test
    void detectsDetailTitleInHeaderBand() {
        assertTrue(HealTroopsRoutine.isChiefOrderDetailText("Rush Job"));
    }

    @Test
    void detectsBusyInfirmaryRadialAndTimerEvidence() {
        assertTrue(HealTroopsRoutine.isBusyRadialText("Details Finish Speedup Heal"));
        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence(
                "Details Finish Speedup Heal", "01:21:45"));
        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence("Details Heal", "01:21:45"));
        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence("Details Heal", ""));
        assertFalse(HealTroopsRoutine.isBusyRadialText("Details Heal"));
        assertTrue(HealTroopsRoutine.isBusyInfirmaryEvidence("Infirmary Details Finish mSpeedup aHealll", ""));
    }

    @Test
    void finishAndSpeedupNeedTheInfirmaryTitleOrHealCaption() {
        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence("ssearch Cent Finish Speedup Research", ""));
        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence("Finish Speedup", "00:17:08"));
        assertFalse(HealTroopsRoutine.isBusyInfirmaryEvidence("Infirmary Details Heal", "00:1703"));
    }
}
