package dev.frostguard.engine.calibration;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.engine.service.ConfigService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

/**
 * Runtime feature flags for the recognition-layer adaptive calibration engine.
 * Calibration defaults to off until enabled; telemetry defaults to on so
 * baseline recognition latency and capture counts are measurable.
 */
public final class AdaptiveCalibrationSettings {

    private static final Logger logger = LoggerFactory.getLogger(AdaptiveCalibrationSettings.class);
    private static final long CACHE_TTL_NS = 2_000_000_000L;

    private static volatile Boolean testEnabledOverride;
    private static volatile Boolean testTelemetryOverride;
    private static volatile boolean cachedEnabled = Boolean.parseBoolean(
            ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_ENABLED_BOOL.getDefaultValue());
    private static volatile boolean cachedTelemetry = Boolean.parseBoolean(
            ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_TELEMETRY_BOOL.getDefaultValue());
    private static volatile long cacheExpiresAtNs;

    private AdaptiveCalibrationSettings() {
    }

    public static boolean enabled() {
        Boolean override = testEnabledOverride;
        if (override != null) {
            return override;
        }
        refreshCacheIfDue();
        return cachedEnabled;
    }

    public static boolean telemetryEnabled() {
        Boolean override = testTelemetryOverride;
        if (override != null) {
            return override;
        }
        refreshCacheIfDue();
        return cachedTelemetry;
    }

    /** Clears the short-lived settings cache so a UI toggle takes effect immediately. */
    public static void invalidateCache() {
        cacheExpiresAtNs = 0L;
    }

    static boolean enabled(Map<String, String> settings) {
        return readBoolean(settings, ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_ENABLED_BOOL);
    }

    static boolean telemetryEnabled(Map<String, String> settings) {
        return readBoolean(settings, ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_TELEMETRY_BOOL);
    }

    static void setTestOverrides(Boolean enabled, Boolean telemetry) {
        testEnabledOverride = enabled;
        testTelemetryOverride = telemetry;
    }

    static void clearTestOverrides() {
        testEnabledOverride = null;
        testTelemetryOverride = null;
        cacheExpiresAtNs = 0L;
    }

    private static void refreshCacheIfDue() {
        long now = System.nanoTime();
        if (now < cacheExpiresAtNs) {
            return;
        }
        try {
            Map<String, String> settings = ConfigService.obtain().loadGlobalSettings();
            cachedEnabled = readBoolean(settings, ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_ENABLED_BOOL);
            cachedTelemetry = readBoolean(settings, ConfigurationKeyEnum.ADAPTIVE_CALIBRATION_TELEMETRY_BOOL);
            cacheExpiresAtNs = now + CACHE_TTL_NS;
        } catch (RuntimeException failure) {
            logger.debug("Adaptive calibration settings unavailable, using cached/default values: {}",
                    failure.toString());
            cacheExpiresAtNs = now + CACHE_TTL_NS;
        }
    }

    private static boolean readBoolean(Map<String, String> settings, ConfigurationKeyEnum key) {
        String raw = settings == null ? null : settings.get(key.name());
        if (raw == null || raw.isBlank()) {
            return Boolean.parseBoolean(key.getDefaultValue());
        }
        return Boolean.parseBoolean(raw);
    }
}
