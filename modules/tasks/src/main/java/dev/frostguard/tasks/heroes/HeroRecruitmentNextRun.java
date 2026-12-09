package dev.frostguard.tasks.heroes;

import java.time.LocalDateTime;

/**
 * Picks the next Hero Recruitment check. A missing read on one chest must not
 * replace a validated timer from the other with a one-minute retry.
 */
final class HeroRecruitmentNextRun {
    private HeroRecruitmentNextRun() {
    }

    static LocalDateTime choose(LocalDateTime advanced, LocalDateTime epic, LocalDateTime fallback) {
        if (advanced == null && epic == null) {
            return fallback;
        }
        if (advanced == null) {
            return epic;
        }
        if (epic == null) {
            return advanced;
        }
        return advanced.isBefore(epic) ? advanced : epic;
    }
}
