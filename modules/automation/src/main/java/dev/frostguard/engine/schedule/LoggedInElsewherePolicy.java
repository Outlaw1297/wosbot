package dev.frostguard.engine.schedule;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.Optional;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.service.ConfigService;

/** Resolves leave-alone timing for the logged-in-elsewhere Tips dialog. */
public final class LoggedInElsewherePolicy {

    public static final int DEFAULT_PROFILE_PAUSE_MINUTES = 15;
    public static final int MAX_LEAVE_ALONE_MINUTES = 10_080;

    private LoggedInElsewherePolicy() {
    }

    /** Global Config minutes. 0 = pause only the detecting profile. */
    public static int leaveAloneMinutes() {
        return leaveAloneMinutes(ConfigService.obtain().loadGlobalSettings());
    }

    public static int leaveAloneMinutes(Map<String, String> settings) {
        String raw = settings == null
                ? null
                : settings.get(ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.name());
        if (raw == null || raw.isBlank()) {
            raw = ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.getDefaultValue();
        }
        try {
            int parsed = Integer.parseInt(raw.trim());
            if (parsed < 0) {
                return 0;
            }
            return Math.min(parsed, MAX_LEAVE_ALONE_MINUTES);
        } catch (NumberFormatException ignored) {
            return 0;
        }
    }

    public static boolean leaveEmulatorAlone() {
        return leaveAloneMinutes() > 0;
    }

    public static LocalDateTime retryAt(AccountDescriptor profile) {
        int leaveAlone = leaveAloneMinutes();
        if (leaveAlone > 0) {
            return LocalDateTime.now().plusMinutes(leaveAlone);
        }
        long profileMinutes = Optional.ofNullable(profile)
                .map(AccountDescriptor::getReconnectionTime)
                .filter(v -> v > 0)
                .orElse((long) DEFAULT_PROFILE_PAUSE_MINUTES);
        return LocalDateTime.now().plusMinutes(profileMinutes);
    }
}
