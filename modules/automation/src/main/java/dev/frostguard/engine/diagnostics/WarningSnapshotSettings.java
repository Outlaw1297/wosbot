package dev.frostguard.engine.diagnostics;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.engine.service.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Captures a diagnostic screenshot on task warnings and errors without pausing
 * the profile queue. A missing row stays off; unreadable settings stay off.
 */
public final class WarningSnapshotSettings {

    private static final Logger logger = LoggerFactory.getLogger(WarningSnapshotSettings.class);

    private WarningSnapshotSettings() {
    }

    public static boolean enabled() {
        try {
            return enabled(ConfigService.obtain().loadGlobalSettings());
        } catch (RuntimeException failure) {
            logger.warn("Warning-snapshot setting could not be read: {}", failure.toString());
            return false;
        }
    }

    static boolean enabled(Map<String, String> settings) {
        String raw = settings == null
                ? null
                : settings.get(ConfigurationKeyEnum.SNAPSHOT_ON_WARNING_BOOL.name());
        if (raw == null || raw.isBlank()) {
            return Boolean.parseBoolean(
                    ConfigurationKeyEnum.SNAPSHOT_ON_WARNING_BOOL.getDefaultValue());
        }
        return Boolean.parseBoolean(raw);
    }
}
