package dev.frostguard.tasks.city;

import dev.frostguard.vision.convert.GameTimeUtils;
import java.time.Duration;

/**
 * Parses the countdown on a Building Queue sidebar row.
 *
 * <p>The row always shows {@code HH:mm:ss}, with a {@code Nd} prefix past one
 * day. On 15 Dec 2026 the old digits-only read turned {@code 1d 10:23:23}
 * into {@code d102323}, and the routine scheduled from 10:23:23. A day marker
 * without a readable day count is therefore rejected rather than guessed.
 */
final class BuildingQueueTimer {

    private static final int CLOCK_DIGITS = 6;

    private BuildingQueueTimer() {
    }

    /** Remaining time, or {@code null} when the text is not a complete countdown. */
    static Duration parse(String ocrText) {
        if (!looksLikeTimer(ocrText) || !GameTimeUtils.isAcceptedFormat(ocrText)) {
            return null;
        }
        try {
            return GameTimeUtils.parseDuration(ocrText);
        } catch (IllegalArgumentException rejected) {
            return null;
        }
    }

    /** True when the text carries at least a full {@code HH:mm:ss} worth of digits. */
    static boolean looksLikeTimer(String ocrText) {
        return ocrText != null && ocrText.replaceAll("\\D", "").length() >= CLOCK_DIGITS;
    }
}
