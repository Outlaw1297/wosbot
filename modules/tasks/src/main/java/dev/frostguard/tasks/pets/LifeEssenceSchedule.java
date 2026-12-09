package dev.frostguard.tasks.pets;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Backoff when the Daily Life Essence row is genuinely absent. Missing rows must
 * not share the short capture-retry ladder used for transient nav failures.
 */
final class LifeEssenceSchedule {

    static final Duration ABSENT_ROW_PARK = Duration.ofHours(6);

    private LifeEssenceSchedule() {
    }

    static LocalDateTime absentRowPark(LocalDateTime now) {
        return now.plus(ABSENT_ROW_PARK);
    }
}
