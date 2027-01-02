package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Optional;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.service.CityShieldService;

/**
 * Maintain recheck math and SvS/event window + cooldown scheduling for city shields.
 *
 * <p>Maintain re-applies once remaining cover is at or under the profile's
 * {@link ConfigurationKeyEnum#CITY_SHIELD_REAPPLY_MINUTES_INT} lead time
 * (default 60 minutes), including all the way to expiry. Longer timers schedule
 * the next visit when that window opens. Near-expiry accounts also pass ordinary
 * profiles in the emulator slot queue.
 *
 * <p>Event windows run from a configured UTC start through the next UTC midnight.
 * After the window ends, the next start advances by the configured cooldown days
 * (default 28). Incomplete UTC starts do not produce a plan.
 */
public final class CityShieldSchedule {

    public static final int DEFAULT_COOLDOWN_DAYS = 28;
    /** Default maintain re-apply lead when the profile has no valid minutes set. */
    public static final int DEFAULT_REAPPLY_MINUTES = 60;
    /** Soft upper bound so a typo cannot schedule multi-day wakeups. */
    public static final int MAX_REAPPLY_MINUTES = 24 * 60;
    /** Critical band used for logging when remaining is especially short. */
    public static final Duration CRITICAL_REMAINING = Duration.ofMinutes(15);
    public static final Duration OPEN_FAILED_RETRY = Duration.ofMinutes(10);
    public static final Duration APPLY_FAILED_RETRY = Duration.ofMinutes(15);
    public static final int URGENT_TASK_PRIORITY = 930;
    public static final int NORMAL_TASK_PRIORITY = 200;

    private static final DateTimeFormatter CONFIG_DATE_TIME =
            DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm");

    private CityShieldSchedule() {
    }

    public static int reapplyMinutes(AccountDescriptor profile) {
        Integer configured = profile == null
                ? null
                : profile.getConfig(ConfigurationKeyEnum.CITY_SHIELD_REAPPLY_MINUTES_INT, Integer.class);
        if (configured == null || configured < 1) {
            return DEFAULT_REAPPLY_MINUTES;
        }
        return Math.min(configured, MAX_REAPPLY_MINUTES);
    }

    public static Duration reapplyLead(AccountDescriptor profile) {
        return Duration.ofMinutes(reapplyMinutes(profile));
    }

    /**
     * Next maintain visit from a live remaining timer. Schedules entry into the
     * configured re-apply lead; already inside that window (or unprotected) runs now.
     */
    public static LocalDateTime maintainNextCheck(LocalDateTime now, Duration remaining) {
        return maintainNextCheck(now, remaining, Duration.ofMinutes(DEFAULT_REAPPLY_MINUTES));
    }

    public static LocalDateTime maintainNextCheck(
            LocalDateTime now, Duration remaining, AccountDescriptor profile) {
        return maintainNextCheck(now, remaining, reapplyLead(profile));
    }

    public static LocalDateTime maintainNextCheck(
            LocalDateTime now, Duration remaining, Duration lead) {
        if (now == null) {
            throw new IllegalArgumentException("now");
        }
        Duration window = normalizeLead(lead);
        if (shouldReapply(remaining, window)) {
            return now;
        }
        return now.plus(remaining.minus(window));
    }

    /** True when unprotected or remaining is at/under the default 60-minute lead. */
    public static boolean shouldReapply(Duration remaining) {
        return shouldReapply(remaining, Duration.ofMinutes(DEFAULT_REAPPLY_MINUTES));
    }

    public static boolean shouldReapply(Duration remaining, AccountDescriptor profile) {
        return shouldReapply(remaining, reapplyLead(profile));
    }

    public static boolean shouldReapply(Duration remaining, Duration lead) {
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            return true;
        }
        return remaining.compareTo(normalizeLead(lead)) <= 0;
    }

    /**
     * Keep the current shield when it already covers the event window, or when
     * remaining cover is still outside the reapply lead. Buy or replace only
     * after that lead opens.
     */
    public static boolean alreadyCovered(Duration remaining, Duration minimumCover, AccountDescriptor profile) {
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            return false;
        }
        if (minimumCover != null && remaining.compareTo(minimumCover) >= 0) {
            return true;
        }
        return !shouldReapply(remaining, profile);
    }

    /** True when remaining is at/under 15m (or unprotected), capped by the lead. */
    public static boolean isCritical(Duration remaining) {
        return isCritical(remaining, Duration.ofMinutes(DEFAULT_REAPPLY_MINUTES));
    }

    public static boolean isCritical(Duration remaining, AccountDescriptor profile) {
        return isCritical(remaining, reapplyLead(profile));
    }

    public static boolean isCritical(Duration remaining, Duration lead) {
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            return true;
        }
        Duration window = normalizeLead(lead);
        Duration critical = CRITICAL_REMAINING.compareTo(window) <= 0 ? CRITICAL_REMAINING : window;
        return remaining.compareTo(critical) <= 0;
    }

    public static boolean isUrgent(Duration remaining) {
        return shouldReapply(remaining);
    }

    public static boolean isUrgent(Duration remaining, AccountDescriptor profile) {
        return shouldReapply(remaining, profile);
    }

    public static boolean preferFree(AccountDescriptor profile) {
        if (profile == null) {
            return true;
        }
        Boolean configured = profile.getConfig(ConfigurationKeyEnum.CITY_SHIELD_PREFER_FREE_BOOL, Boolean.class);
        return configured == null || Boolean.TRUE.equals(configured);
    }

    /** When true, empty backpack Use may Buy &amp; Use with gems then confirm spend. */
    public static boolean buyWithGems(AccountDescriptor profile) {
        if (profile == null) {
            return true;
        }
        Boolean configured = profile.getConfig(ConfigurationKeyEnum.CITY_SHIELD_BUY_WITH_GEMS_BOOL, Boolean.class);
        return configured == null || Boolean.TRUE.equals(configured);
    }

    /**
     * True when this shield task should pass ordinary profiles for an emulator slot.
     *
     * @param untilDue time until the task is due; cover is judged at that moment
     */
    static boolean urgentForSlot(AccountDescriptor profile, boolean eventTask, Duration untilDue, Clock clock) {
        if (profile == null || profile.getId() == null) {
            return false;
        }
        ConfigurationKeyEnum key = eventTask
                ? ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL
                : ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL;
        if (!Boolean.TRUE.equals(profile.getConfig(key, Boolean.class))) {
            return false;
        }
        if (eventTask && !resolveEvent(profile, clock, ZoneId.systemDefault())
                .map(EventPlan::insideWindow).orElse(false)) {
            return false;
        }
        Duration remaining = CityShieldService.getServices().remaining(profile.getId());
        return shouldReapply(remaining.minus(untilDue), profile);
    }

    public static int taskPriority(AccountDescriptor profile, boolean eventTask) {
        if (profile == null) {
            return NORMAL_TASK_PRIORITY;
        }
        Duration remaining = CityShieldService.getServices().remaining(profile.getId());
        if (eventTask) {
            Optional<EventPlan> plan = resolveEvent(profile);
            if (plan.isPresent() && plan.get().insideWindow()) {
                return URGENT_TASK_PRIORITY;
            }
        }
        return isUrgent(remaining, profile) ? URGENT_TASK_PRIORITY : NORMAL_TASK_PRIORITY;
    }

    public static LocalDateTime openFailedRetry(LocalDateTime now) {
        return now.plus(OPEN_FAILED_RETRY);
    }

    public static LocalDateTime applyFailedRetry(LocalDateTime now) {
        return now.plus(APPLY_FAILED_RETRY);
    }

    /** UTC midnight following the calendar day of {@code startUtc}. */
    public static LocalDateTime windowEndUtc(LocalDateTime startUtc) {
        return startUtc.toLocalDate().plusDays(1).atStartOfDay();
    }

    public static LocalDateTime advanceStart(LocalDateTime startUtc, int cooldownDays) {
        int days = cooldownDays < 1 ? DEFAULT_COOLDOWN_DAYS : cooldownDays;
        return startUtc.plusDays(days);
    }

    public static Optional<EventPlan> resolveEvent(AccountDescriptor profile) {
        return resolveEvent(profile, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static Optional<EventPlan> resolveEvent(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (profile == null) {
            return Optional.empty();
        }
        Optional<LocalDateTime> configured = configuredEventStart(profile);
        if (configured.isEmpty()) {
            return Optional.empty();
        }
        int cooldownDays = cooldownDays(profile);
        return Optional.of(resolveEventWindow(configured.get(), cooldownDays, clock, queueZone));
    }

    public static EventPlan resolveEventWindow(
            LocalDateTime configuredStartUtc,
            int cooldownDays,
            Clock clock,
            ZoneId queueZone) {
        int days = cooldownDays < 1 ? DEFAULT_COOLDOWN_DAYS : cooldownDays;
        LocalDateTime nowUtc = LocalDateTime.ofInstant(Instant.now(clock), ZoneOffset.UTC);

        LocalDateTime start = configuredStartUtc;
        LocalDateTime end = windowEndUtc(start);
        while (!nowUtc.isBefore(end)) {
            start = advanceStart(start, days);
            end = windowEndUtc(start);
        }

        boolean inside = !nowUtc.isBefore(start) && nowUtc.isBefore(end);
        LocalDateTime nextRunUtc = inside ? nowUtc : start;
        LocalDateTime nextRunQueue = LocalDateTime.ofInstant(
                nextRunUtc.toInstant(ZoneOffset.UTC), queueZone);
        return new EventPlan(start, end, days, inside, nextRunQueue);
    }

    public static CityShieldDurationEnum duration(AccountDescriptor profile) {
        if (profile == null) {
            return CityShieldDurationEnum.HOURS_8;
        }
        String raw = profile.getConfig(ConfigurationKeyEnum.CITY_SHIELD_DURATION_STRING, String.class);
        return CityShieldDurationEnum.fromConfig(raw);
    }

    public static int cooldownDays(AccountDescriptor profile) {
        Integer configured = profile == null
                ? null
                : profile.getConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_COOLDOWN_DAYS_INT, Integer.class);
        if (configured == null || configured < 1) {
            return DEFAULT_COOLDOWN_DAYS;
        }
        return configured;
    }

    public static Optional<LocalDateTime> configuredEventStart(AccountDescriptor profile) {
        if (profile == null) {
            return Optional.empty();
        }
        return profile.getConfigs().stream()
                .filter(config -> ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING
                        .equals(config.getSettingKey())
                        || ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING.name()
                                .equalsIgnoreCase(String.valueOf(config.getSettingKey())))
                .map(config -> config.getRawValue())
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .flatMap(CityShieldSchedule::parseActivation);
    }

    public static String formatPersisted(LocalDateTime utcDateTime) {
        return utcDateTime.format(CONFIG_DATE_TIME);
    }

    private static Duration normalizeLead(Duration lead) {
        if (lead == null || lead.isZero() || lead.isNegative()) {
            return Duration.ofMinutes(DEFAULT_REAPPLY_MINUTES);
        }
        long minutes = Math.min(lead.toMinutes(), MAX_REAPPLY_MINUTES);
        if (minutes < 1L) {
            return Duration.ofMinutes(DEFAULT_REAPPLY_MINUTES);
        }
        return Duration.ofMinutes(minutes);
    }

    private static Optional<LocalDateTime> parseActivation(String value) {
        try {
            return Optional.of(LocalDateTime.parse(value.trim(), CONFIG_DATE_TIME));
        } catch (DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    public record EventPlan(
            LocalDateTime startUtc,
            LocalDateTime endUtc,
            int cooldownDays,
            boolean insideWindow,
            LocalDateTime nextRun) {
    }
}
