package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.TpDailyTaskEnum;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.Set;

/**
 * Intel and Bear Trap turn auto-join off while they need the marches and queue it again afterwards.
 * One activation lasts eight hours, so it is worth postponing only when such a task is about to run.
 * Looking at the next queued tasks instead of the time kept auto-join off for an hour between two
 * hourly Intel runs on 30 Dec 2026.
 */
final class AutojoinActivationPolicy {

    static final Set<TpDailyTaskEnum> AUTOJOIN_RESET_TASKS = Set.of(
            TpDailyTaskEnum.INTEL,
            TpDailyTaskEnum.BEAR_TRAP);

    static final Duration RESET_WINDOW = Duration.ofMinutes(5);

    private AutojoinActivationPolicy() {
    }

    /** Postpones only once in a row, so a task that keeps retrying cannot keep auto-join off. */
    static Optional<LocalDateTime> postponeUntil(Optional<LocalDateTime> resetTaskDue, LocalDateTime now,
            boolean alreadyPostponed) {
        if (alreadyPostponed) {
            return Optional.empty();
        }
        return resetTaskDue
                .filter(due -> !due.isAfter(now.plus(RESET_WINDOW)))
                .map(due -> (due.isAfter(now) ? due : now).plus(RESET_WINDOW));
    }
}
