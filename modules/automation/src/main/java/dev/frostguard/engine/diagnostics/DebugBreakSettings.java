package dev.frostguard.engine.diagnostics;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.engine.service.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Pauses the profile queue on the first task warning or error when the operator
 * turns that on for testing. A missing row stays off. An unreadable settings
 * store stays off so a config failure does not freeze every queue.
 */
public final class DebugBreakSettings {

    private static final Logger logger = LoggerFactory.getLogger(DebugBreakSettings.class);

    private DebugBreakSettings() {
    }

    public static boolean enabled() {
        try {
            return enabled(ConfigService.obtain().loadGlobalSettings());
        } catch (RuntimeException failure) {
            logger.warn("Debug-break setting could not be read: {}", failure.toString());
            return false;
        }
    }

    static boolean enabled(Map<String, String> settings) {
        String raw = settings == null
                ? null
                : settings.get(ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.name());
        if (raw == null || raw.isBlank()) {
            return Boolean.parseBoolean(
                    ConfigurationKeyEnum.DEBUG_BREAK_ON_ERROR_BOOL.getDefaultValue());
        }
        return Boolean.parseBoolean(raw);
    }
}
