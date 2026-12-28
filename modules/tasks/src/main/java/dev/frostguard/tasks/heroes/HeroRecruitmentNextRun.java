package dev.frostguard.tasks.heroes;

import java.time.LocalDateTime;

/**
 * Picks the next Hero Recruitment check. A missing read is an unknown outcome,
 * so it is retried no later than the fallback even when the other timer is known.
 */
final class HeroRecruitmentNextRun {
    private HeroRecruitmentNextRun() {
    }

    static LocalDateTime choose(LocalDateTime advanced, LocalDateTime epic, LocalDateTime fallback) {
        LocalDateTime first = advanced == null ? fallback : advanced;
        LocalDateTime second = epic == null ? fallback : epic;
        return first.isBefore(second) ? first : second;
    }
}
