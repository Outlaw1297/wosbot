package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Set;

import dev.frostguard.api.configs.TpDailyTaskEnum;

/**
 * Signing in to another account takes about a minute, often for a task of a few seconds. So a due
 * task may wait until more work has gathered on its account. On 29-30 Dec 2026 seven accounts
 * needed 231 minutes of sign-ins for 188 minutes of tasks in one night.
 *
 * <p>Only the change to another account waits. An account that is signed in runs its due tasks at once.
 */
final class ProfileSwitchWait {

    static final int MAX_MINUTES = 60;

    /** Startup, tasks bound to a moment, and tasks other players or a chosen time depend on. */
    private static final Set<TpDailyTaskEnum> URGENT = EnumSet.of(
            TpDailyTaskEnum.INITIALIZE,
            TpDailyTaskEnum.SKIP_TUTORIAL,
            TpDailyTaskEnum.CREATE_CHARACTER,
            TpDailyTaskEnum.BEAR_TRAP,
            TpDailyTaskEnum.EVENT_POLAR_TERROR,
            TpDailyTaskEnum.EVENT_BERSERK_CRYPTID,
            TpDailyTaskEnum.CITY_SHIELD_MAINTAIN,
            TpDailyTaskEnum.CITY_SHIELD_EVENT,
            TpDailyTaskEnum.CUSTOM_TASK);

    private ProfileSwitchWait() { }

    static Duration ofMinutes(Integer configured) {
        return Duration.ofMinutes(configured == null ? 0 : Math.max(0, Math.min(MAX_MINUTES, configured)));
    }

    static boolean isUrgent(TpDailyTaskEnum task) {
        return task == null || URGENT.contains(task);
    }

    /**
     * When a task is reason enough to change accounts. The wait never reaches into the last stretch
     * before the daily reset, because daily attempts that are not used by then are lost.
     */
    static LocalDateTime readyAt(TpDailyTaskEnum task, LocalDateTime due, Duration wait, LocalDateTime dailyReset) {
        if (wait.isZero() || isUrgent(task)) {
            return due;
        }
        LocalDateTime waited = due.plus(wait);
        LocalDateTime latest = dailyReset.minus(wait);
        if (!waited.isAfter(latest)) {
            return waited;
        }
        return due.isAfter(latest) ? due : latest;
    }
}
