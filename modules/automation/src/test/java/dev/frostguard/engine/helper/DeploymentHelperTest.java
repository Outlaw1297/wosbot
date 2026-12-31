package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.OcrSettingsData.TextLayout;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;

class DeploymentHelperTest {

    @TempDir
    Path workspace;

    @Test
    void readsFinalSingleDigitCostWithoutHeroKnowledge() {
        DeploymentHelper helper = helperReturning("00:00:36", "9");

        DeploymentScreenRead read = helper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);

        assertEquals(36, read.travelTimeSeconds());
        assertEquals(9, read.staminaCost());
        assertFalse(read.staminaCostFallback());
        assertEquals(TextLayout.SINGLE_LINE, CommonOCRSettings.SPENT_STAMINA_SETTINGS.textLayout());
    }

    @Test
    void fallsBackConservativelyWhenCostIsOutsideActionRange() {
        DeploymentHelper helper = helperReturning("", "22");

        DeploymentScreenRead read = helper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);

        assertEquals(0, read.travelTimeSeconds());
        assertEquals(10, read.staminaCost());
        assertTrue(read.staminaCostFallback());
    }

    @Test
    void usesTheSecondaryPassWhenBothCropsAgree() {
        DeploymentHelper helper = helperReturning("00:00:16", "", "9", "9");

        DeploymentScreenRead read = helper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);

        assertEquals(9, read.staminaCost());
        assertFalse(read.staminaCostFallback());
    }

    @Test
    void ignoresDisagreeingSecondaryCrops() {
        DeploymentHelper helper = helperReturning("00:00:16", "", "9", "3");

        DeploymentScreenRead read = helper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);

        assertEquals(10, read.staminaCost());
        assertTrue(read.staminaCostFallback());
    }

    @Test
    void retainsTheFrameOfAnUnreadableCost() throws Exception {
        RawImageData frame = new RawImageData() {
            @Override
            public boolean isValid() {
                return false;
            }
        };
        frame.setFrameBytes(new byte[2 * 2 * 4]);
        frame.setScanlineWidth(2);
        frame.setScanlineCount(2);
        frame.setColorDepth(32);
        assertFalse(frame.isValid());
        DeploymentHelper helper = new DeploymentHelper(null, "test", null,
                new ResilientOcrExecutor<>((config, topLeft, bottomRight) -> ""),
                new ResilientOcrExecutor<>((config, topLeft, bottomRight) -> "00:00:16"),
                profile()) {
            @Override
            DiagnosticSnapshotStore diagnosticSnapshotStore() {
                return new DiagnosticSnapshotStore(workspace);
            }

            @Override
            RawImageData captureDiagnosticFrame() {
                return frame;
            }
        };

        assertTrue(helper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST).staminaCostFallback());

        try (var files = Files.walk(workspace.resolve("logs/snapshot/deployment"))) {
            assertEquals(1, files.filter(path -> path.toString().endsWith("stamina-cost-unreadable.png")).count());
        }
    }

    @Test
    void classifiesDeploymentAsConfirmedOnlyAfterWorldAnchorAppears() {
        assertEquals(DeploymentHelper.LaunchCheck.WORLD_VERIFIED,
                DeploymentHelper.classifyLaunchCheck(false, true));
        assertEquals(DeploymentHelper.LaunchCheck.STILL_ON_DEPLOYMENT,
                DeploymentHelper.classifyLaunchCheck(true, true));
        assertEquals(DeploymentHelper.LaunchCheck.UNKNOWN,
                DeploymentHelper.classifyLaunchCheck(false, false));
    }

    private DeploymentHelper helperReturning(String travelText, String costText) {
        return helperReturning(travelText, costText, costText, costText);
    }

    private DeploymentHelper helperReturning(String travelText, String costText, String plain, String check) {
        ResilientOcrExecutor<Integer> integers = new ResilientOcrExecutor<>(
                (config, topLeft, bottomRight) -> {
                    if (topLeft.equals(CommonGameAreas.SPENT_STAMINA_PLAIN_OCR_AREA.topLeft())) {
                        return plain;
                    }
                    if (topLeft.equals(CommonGameAreas.SPENT_STAMINA_PLAIN_CHECK_OCR_AREA.topLeft())) {
                        return check;
                    }
                    return costText;
                });
        ResilientOcrExecutor<Duration> durations = new ResilientOcrExecutor<>(
                (config, topLeft, bottomRight) -> travelText);
        return new DeploymentHelper(null, "test", null, integers, durations, profile()) {
            @Override
            DiagnosticSnapshotStore diagnosticSnapshotStore() {
                return new DiagnosticSnapshotStore(workspace);
            }

            @Override
            RawImageData captureDiagnosticFrame() {
                return RawImageData.capture(new byte[2 * 2 * 4], 2, 2, 32);
            }
        };
    }

    private static AccountDescriptor profile() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setDisplayName("test");
        return profile;
    }
}
