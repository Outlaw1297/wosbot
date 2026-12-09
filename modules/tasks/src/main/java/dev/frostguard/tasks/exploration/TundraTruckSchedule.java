package dev.frostguard.tasks.exploration;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * Departure-reset scheduling for My Truck. When Remaining Departures is 0/N,
 * the panel shows {@code Reset in HH:MM:SS} (or a day-qualified span).
 */
final class TundraTruckSchedule {

    private static final Pattern RESET_IN = Pattern.compile(
            "(?i)reset\\s*in\\s*(.+)");

    private TundraTruckSchedule() {
    }

    /**
     * @return schedule time from a Reset-in OCR line, or null when absent/unreadable
     */
    static LocalDateTime parseResetIn(String text, LocalDateTime now) {
        if (text == null || text.isBlank() || now == null) {
            return null;
        }
        Matcher matcher = RESET_IN.matcher(text.trim());
        String span = matcher.find() ? matcher.group(1).trim() : null;
        if (span == null || span.isBlank()) {
            // Whole line may already be a bare countdown after OCR noise stripped the words.
            if (!text.toLowerCase().contains("reset")) {
                return null;
            }
            span = text.replaceAll("(?i)reset\\s*in", "").trim();
        }
        if (span.isBlank()) {
            return null;
        }
        try {
            Duration duration = GameTimeUtils.parseDuration(span);
            if (duration.isZero() || duration.isNegative()) {
                return null;
            }
            return now.plus(duration);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
