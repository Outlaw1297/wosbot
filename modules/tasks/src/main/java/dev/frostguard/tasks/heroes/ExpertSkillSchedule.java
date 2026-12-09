package dev.frostguard.tasks.heroes;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Backoff for Expert Skill Training when the Expert List is empty or a visit
 * finds nothing trainable. Badge misses must not retry every priority row.
 */
final class ExpertSkillSchedule {

    static final Duration EMPTY_LIST_PARK = Duration.ofHours(6);
    static final Duration NOTHING_TRAINED_PARK = Duration.ofHours(1);

    private ExpertSkillSchedule() {
    }

    static LocalDateTime emptyListPark(LocalDateTime now) {
        return now.plus(EMPTY_LIST_PARK);
    }

    static LocalDateTime nothingTrainedPark(LocalDateTime now) {
        return now.plus(NOTHING_TRAINED_PARK);
    }
}
