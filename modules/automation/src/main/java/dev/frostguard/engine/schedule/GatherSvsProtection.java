package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/**
 * During an SvS city-shield window, gather marches can be attacked, so Gather
 * recalls and stays idle until the window ends.
 */
public final class GatherSvsProtection {

    /** Above ordinary work, below city-shield urgency. */
    public static final int HOLD_TASK_PRIORITY = 850;

    private GatherSvsProtection() {
    }

    public static boolean holding(AccountDescriptor profile) {
        return holding(profile, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static boolean holding(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (profile == null
                || !Boolean.TRUE.equals(profile.getConfig(
                        ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL, Boolean.class))) {
            return false;
        }
        return CityShieldSchedule.resolveEvent(profile, clock, queueZone)
                .map(CityShieldSchedule.EventPlan::insideWindow)
                .orElse(false);
    }

    public static Optional<LocalDateTime> resumeAt(AccountDescriptor profile) {
        return resumeAt(profile, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static Optional<LocalDateTime> resumeAt(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (!holding(profile, clock, queueZone)) {
            return Optional.empty();
        }
        return CityShieldSchedule.resolveEvent(profile, clock, queueZone)
                .map(plan -> LocalDateTime.ofInstant(plan.endUtc().toInstant(ZoneOffset.UTC), queueZone));
    }

    /**
     * Wake Gather when the hold is active and the saved next run is still before
     * the window end. A Gather visit that already skipped until that end is left alone.
     */
    public static boolean shouldWakeGather(AccountDescriptor profile, LocalDateTime gatherNext) {
        return shouldWakeGather(profile, gatherNext, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static boolean shouldWakeGather(
            AccountDescriptor profile,
            LocalDateTime gatherNext,
            Clock clock,
            ZoneId queueZone) {
        if (profile == null
                || !Boolean.TRUE.equals(profile.getConfig(
                        ConfigurationKeyEnum.GATHER_TASK_BOOL, Boolean.class))) {
            return false;
        }
        Optional<LocalDateTime> resume = resumeAt(profile, clock, queueZone);
        if (resume.isEmpty()) {
            return false;
        }
        return gatherNext == null || gatherNext.isBefore(resume.get().minusMinutes(1));
    }

    public static int taskPriority(AccountDescriptor profile) {
        return holding(profile) ? HOLD_TASK_PRIORITY : 0;
    }
}
