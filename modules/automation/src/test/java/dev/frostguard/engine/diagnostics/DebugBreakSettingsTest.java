package dev.frostguard.engine.diagnostics;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DebugBreakSettingsTest {

    @Test
    void missingSettingStaysOffAndAnExplicitTrueStaysOn() {
        assertEquals("false", ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.getDefaultValue());
        assertFalse(DebugBreakSettings.enabled(null));
        assertFalse(DebugBreakSettings.enabled(Map.of()));
        assertTrue(DebugBreakSettings.enabled(Map.of(
                ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.name(), "true")));
        assertFalse(DebugBreakSettings.enabled(Map.of(
                ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.name(), "false")));
        assertFalse(DebugBreakSettings.enabled(Map.of(
                ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.name(), " ")));
    }
}
