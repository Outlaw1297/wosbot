package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Optional;
import java.util.Set;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Lets an account play its Bear Trap while its active hours are closed.
 *
 * <p>The visit lasts from the arrival of {@link BearTrapParticipationSchedule} to the end of the trap,
 * and only the sign-in and the trap run in it. The account's emulator then comes on top of the
 * configured number: a trap is lost when it waits, and the accounts that keep their normal hours
 * should not lose their emulator to it.</p>
 */
public final class BearTrapOutsideHours {

    private static final Set<TpDailyTaskEnum> VISIT_TASKS = Set.of(
            TpDailyTaskEnum.INITIALIZE, TpDailyTaskEnum.BEAR_TRAP);

    private BearTrapOutsideHours() {
    }

    /** True while the account may only play because of its trap. */
    public static boolean visitOpen(AccountDescriptor profile) {
        return visitOpen(profile, LocalDateTime.now());
    }

    static boolean visitOpen(AccountDescriptor profile, LocalDateTime now) {
        return ProfileActiveHours.of(profile).nextOpening(now).isPresent() && nextOpening(profile, now).isEmpty();
    }

    /** Like {@link ProfileActiveHours#nextOpening}, for the account as a whole. */
    static Optional<LocalDateTime> nextOpening(AccountDescriptor profile, LocalDateTime now) {
        Optional<LocalDateTime> hours = ProfileActiveHours.of(profile).nextOpening(now);
        if (hours.isEmpty() || !enabled(profile)) {
            return hours;
        }
        ZoneId zone = ZoneId.systemDefault();
        Optional<BearTrapParticipationSchedule.Plan> trap = BearTrapParticipationSchedule.resolve(
                profile, Clock.fixed(now.atZone(zone).toInstant(), zone), zone);
        if (trap.isEmpty()) {
            return hours;
        }
        LocalDateTime arrival = LocalDateTime.ofInstant(trap.get().arrival(), zone);
        if (!arrival.isAfter(now)) {
            return Optional.empty();
        }
        return arrival.isBefore(hours.get()) ? Optional.of(arrival) : hours;
    }

    /** The same for one task: a visit opens for the trap only. */
    static Optional<LocalDateTime> nextOpening(AccountDescriptor profile, TpDailyTaskEnum task, LocalDateTime now) {
        return VISIT_TASKS.contains(task)
                ? nextOpening(profile, now)
                : ProfileActiveHours.of(profile).nextOpening(now);
    }

    /** Whether the account will play the trap starting then on an emulator on top of the limit. */
    static boolean extraEmulatorAt(AccountDescriptor profile, Instant start) {
        return enabled(profile) && ProfileActiveHours.of(profile)
                .nextOpening(LocalDateTime.ofInstant(start, ZoneId.systemDefault())).isPresent();
    }

    private static boolean enabled(AccountDescriptor profile) {
        return Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, Boolean.class))
                && Boolean.TRUE.equals(profile.getConfig(
                        ConfigurationKeyEnum.BEAR_TRAP_OUTSIDE_HOURS_BOOL, Boolean.class));
    }
}
