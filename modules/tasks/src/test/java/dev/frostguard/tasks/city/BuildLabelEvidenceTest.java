package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class BuildLabelEvidenceTest {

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
