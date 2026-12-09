package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.Objects;

/** Shared scheduling and OCR decisions for Infirmary / Enlistment Office visits. */
final class MilitaryBuildingSchedule {

    enum VisitOutcome {
        IDLE,
        ACTION_DISPATCHED,
        UNKNOWN
    }

    record ScheduleDecision(VisitOutcome outcome, Duration delay, String reason) {
        ScheduleDecision {
            Objects.requireNonNull(outcome);
            Objects.requireNonNull(delay);
            Objects.requireNonNull(reason);
            if (delay.isNegative() || delay.isZero()) {
                throw new IllegalArgumentException("Schedule delay must be positive.");
            }
        }
    }

    private MilitaryBuildingSchedule() {
    }

    static ScheduleDecision decide(
            VisitOutcome outcome,
            int intervalMinutes,
            int idleHours,
            int unknownRetryMinutes) {
        Objects.requireNonNull(outcome);
        int safeInterval = Math.max(1, intervalMinutes);
        int safeIdleHours = Math.max(1, idleHours);
        int safeRetry = Math.max(1, unknownRetryMinutes);
        return switch (outcome) {
            case IDLE -> new ScheduleDecision(
                    VisitOutcome.IDLE,
                    Duration.ofHours(safeIdleHours),
                    "Nothing actionable; idle delay " + safeIdleHours + "h");
            case ACTION_DISPATCHED -> new ScheduleDecision(
                    VisitOutcome.ACTION_DISPATCHED,
                    Duration.ofMinutes(safeInterval),
                    "Action dispatched; interval " + safeInterval + "m");
            case UNKNOWN -> new ScheduleDecision(
                    VisitOutcome.UNKNOWN,
                    Duration.ofMinutes(safeRetry),
                    "Unknown visit outcome; retry in " + safeRetry + "m");
        };
    }

    static LocalDateTime nextRun(ScheduleDecision decision, LocalDateTime now) {
        Objects.requireNonNull(decision);
        Objects.requireNonNull(now);
        return now.plus(decision.delay());
    }

    static boolean startsWithZero(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        return normalized.startsWith("0");
    }

    static boolean startsWithParenZero(String text) {
        if (text == null || text.isBlank()) {
            return false;
        }
        String normalized = text.trim().toLowerCase(Locale.ROOT);
        return normalized.startsWith("(0)");
    }

    static boolean containsIgnoreCase(String text, String expected) {
        if (text == null || text.isBlank() || expected == null || expected.isBlank()) {
            return false;
        }
        return text.toLowerCase(Locale.ROOT).contains(expected.toLowerCase(Locale.ROOT));
    }
}
