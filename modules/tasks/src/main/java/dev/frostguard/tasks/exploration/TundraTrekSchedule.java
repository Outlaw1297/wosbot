package dev.frostguard.tasks.exploration;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.regex.Pattern;

import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * Backoff for Tundra Trek Automation when the Daily row or Idle/Auto controls
 * are missing. A genuine absent row must not retry every ten minutes.
 */
final class TundraTrekSchedule {

    static final Duration ABSENT_ROW_PARK = Duration.ofHours(6);
    static final Duration CONTROLS_UNAVAILABLE_PARK = Duration.ofHours(6);
    static final Duration OPEN_FAILED_RETRY = Duration.ofMinutes(10);
    static final Duration SUPPLY_TIMER_RETRY = Duration.ofMinutes(5);
    private static final Duration SUPPLY_WINDOW = Duration.ofHours(12);
    private static final Duration SUPPLY_REFRESH_GRACE = Duration.ofSeconds(5);
    private static final Pattern SUPPLY_COUNTDOWN = Pattern.compile("(0?\\d|1[0-2]):[0-5]\\d:[0-5]\\d");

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

    /** Free Trek Supplies refresh at 08:00 and 20:00 UTC. */
    static LocalDateTime nextSupplyRefresh(LocalDateTime now, ZoneId zone) {
        ZonedDateTime utc = now.atZone(zone).withZoneSameInstant(ZoneOffset.UTC);
        ZonedDateTime morning = utc.toLocalDate().atTime(8, 0).atZone(ZoneOffset.UTC);
        ZonedDateTime evening = morning.plusHours(12);
        ZonedDateTime next = utc.isBefore(morning) ? morning
                : utc.isBefore(evening) ? evening
                : morning.plusDays(1);
        return next.plus(SUPPLY_REFRESH_GRACE).withZoneSameInstant(zone).toLocalDateTime();
    }

    static LocalDateTime supplyTimerRetry(LocalDateTime now) {
        return now.plus(SUPPLY_TIMER_RETRY);
    }

    /** Returns the countdown when it fits one supply window, otherwise null. */
    static Duration supplyCountdown(String ocrText) {
        if (ocrText == null || !SUPPLY_COUNTDOWN.matcher(ocrText.trim()).matches()) {
            return null;
        }
        Duration countdown = GameTimeUtils.parseDuration(ocrText.trim());
        if (countdown == null || countdown.isZero() || countdown.isNegative()
                || countdown.compareTo(SUPPLY_WINDOW) > 0) {
            return null;
        }
        return countdown;
    }
}
