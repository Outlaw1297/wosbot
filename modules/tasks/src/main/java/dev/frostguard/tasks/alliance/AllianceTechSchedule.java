package dev.frostguard.tasks.alliance;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Backoff when Alliance Tech has no thumbs-up recommendation after a full tree
 * scan. That miss must not retry every ten minutes.
 */
final class AllianceTechSchedule {

    static final Duration THUMBS_ABSENT_PARK = Duration.ofHours(6);
    static final Duration NAV_FAILED_RETRY = Duration.ofMinutes(10);
    static final Duration INCOMPLETE_SCAN_RETRY = Duration.ofHours(1);

    private AllianceTechSchedule() {
    }

    static LocalDateTime thumbsAbsentPark(LocalDateTime now) {
        return now.plus(THUMBS_ABSENT_PARK);
    }

    static LocalDateTime incompleteScanRetry(LocalDateTime now) {
        return now.plus(INCOMPLETE_SCAN_RETRY);
    }

    static LocalDateTime navFailedRetry(LocalDateTime now) {
        return now.plus(NAV_FAILED_RETRY);
    }
}
