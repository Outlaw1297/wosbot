package dev.frostguard.tasks.exploration;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Backoff for Tundra Trek Automation when the Daily row or Idle/Auto controls
 * are missing. A genuine absent row must not retry every ten minutes.
 */
final class TundraTrekSchedule {

    static final Duration ABSENT_ROW_PARK = Duration.ofHours(6);
    static final Duration CONTROLS_UNAVAILABLE_PARK = Duration.ofHours(6);
    static final Duration OPEN_FAILED_RETRY = Duration.ofMinutes(10);

    private TundraTrekSchedule() {
    }

    static LocalDateTime absentRowPark(LocalDateTime now) {
        return now.plus(ABSENT_ROW_PARK);
    }

    static LocalDateTime controlsUnavailablePark(LocalDateTime now) {
        return now.plus(CONTROLS_UNAVAILABLE_PARK);
    }

    static LocalDateTime openFailedRetry(LocalDateTime now) {
        return now.plus(OPEN_FAILED_RETRY);
    }
}
