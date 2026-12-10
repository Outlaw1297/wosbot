package dev.frostguard.engine.diagnostics;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import java.util.Map;
import org.junit.jupiter.api.Test;

class WarningSnapshotSettingsTest {

    @Test
    void defaultsToOffAndHonorsStoredBoolean() {
        assertFalse(WarningSnapshotSettings.enabled(null));
        assertFalse(WarningSnapshotSettings.enabled(Map.of()));
        assertTrue(WarningSnapshotSettings.enabled(Map.of(
                ConfigurationKeyEnum.SNAPSHOT_ON_WARNING_BOOL.name(), "true")));
        assertFalse(WarningSnapshotSettings.enabled(Map.of(
                ConfigurationKeyEnum.SNAPSHOT_ON_WARNING_BOOL.name(), "false")));
        assertFalse(WarningSnapshotSettings.enabled(Map.of(
                ConfigurationKeyEnum.SNAPSHOT_ON_WARNING_BOOL.name(), "not-a-bool")));
    }
}
