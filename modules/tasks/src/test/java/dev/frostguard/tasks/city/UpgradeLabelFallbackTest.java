package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.PointData;

class UpgradeLabelFallbackTest {

    @Test
    void confirmsUpgradeLabelEvenWithLightOcrNoise() {
        assertTrue(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("Upgrade"));
        assertTrue(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("  UPGRADE! "));
        assertTrue(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("Details Upgrade"));
    }

    @Test
    void rejectsUnrelatedOrBlankLabels() {
        assertFalse(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("Details"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("Research"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow("Train"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow(""));
        assertFalse(UpgradeBuildingsRoutine.confirmsUpgradeLabelBelow(null));
    }

    @Test
    void rejectsBottomNavBackpackFalsePositiveEvenAtRelaxedScore() {
        assertFalse(UpgradeBuildingsRoutine.acceptsRelaxedUpgradeHit(
                new PointData(305, 1227), "Backpack"));
        assertFalse(UpgradeBuildingsRoutine.acceptsRelaxedUpgradeHit(
                new PointData(305, 1227), ""));
    }

    @Test
    void acceptsMidScreenRelaxedHitWhenLabelIsBlankOrUpgrade() {
        assertTrue(UpgradeBuildingsRoutine.acceptsRelaxedUpgradeHit(
                new PointData(540, 720), ""));
        assertTrue(UpgradeBuildingsRoutine.acceptsRelaxedUpgradeHit(
                new PointData(540, 720), "Upgrade"));
        assertFalse(UpgradeBuildingsRoutine.acceptsRelaxedUpgradeHit(
                new PointData(540, 720), "Details"));
    }

    @Test
    void radialUpgradeOcrAcceptsIdleStripAndRejectsBusyFinishSpeedup() {
        assertTrue(UpgradeBuildingsRoutine.confirmsRadialUpgradeText("Details Upgrade Scale"));
        assertTrue(UpgradeBuildingsRoutine.confirmsRadialUpgradeText("Details Upgrade Fire Crystal"));
        assertFalse(UpgradeBuildingsRoutine.confirmsRadialUpgradeText("Details Finish Speedup Train"));
        assertFalse(UpgradeBuildingsRoutine.confirmsRadialUpgradeText("Details"));
        assertFalse(UpgradeBuildingsRoutine.confirmsRadialUpgradeText(""));
    }

    @Test
    void buildLabelRequiresFullBuildStemNotHandGarbage() {
        assertTrue(UpgradeBuildingsRoutine.confirmsBuildLabel("build"));
        assertTrue(UpgradeBuildingsRoutine.confirmsBuildLabel("build00"));
        assertFalse(UpgradeBuildingsRoutine.confirmsBuildLabel("bouo"));
        assertFalse(UpgradeBuildingsRoutine.confirmsBuildLabel("buoooo"));
        assertFalse(UpgradeBuildingsRoutine.confirmsBuildLabel("bui"));
    }

    @Test
    void unmetBuildRequirementsNeedObtainAndRequiresEvidence() {
        assertTrue(UpgradeBuildingsRoutine.confirmsUnmetBuildRequirementsText(
                "Requires 0/1 Obtain 0/1"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUnmetBuildRequirementsText("Obtain more packs"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUnmetBuildRequirementsText("Requires wood"));
        assertFalse(UpgradeBuildingsRoutine.confirmsUnmetBuildRequirementsText(""));
    }
}
