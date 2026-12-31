package dev.frostguard.tasks.city;

import dev.frostguard.vision.convert.GameTimeUtils;
import java.time.Duration;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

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
    /** Floating reward text and the opening sidebar can cover a row for a moment. */
    static final long REREAD_DELAY_MS = 800L;

    // The progress bar can hide one colon, e.g. 9d0142:49 for 9d 01:42:49.
    private static final Pattern MISSING_FIRST_COLON =
            Pattern.compile("^((?:(?:[0-9]{1,2}|[il])d)?)([0-9]{2})([0-9]{2}):([0-9]{2})$");
    private static final Pattern MISSING_SECOND_COLON =
            Pattern.compile("^((?:(?:[0-9]{1,2}|[il])d)?)([0-9]{2}):([0-9]{2})([0-9]{2})$");

    private BuildingQueueTimer() {
    }

    /** Remaining time, or {@code null} when the text is not a complete countdown. */
    static Duration parse(String ocrText) {
        if (!looksLikeTimer(ocrText)) {
            return null;
        }
        String text = GameTimeUtils.isAcceptedFormat(ocrText) ? ocrText : restoreColon(ocrText);
        if (text == null || !GameTimeUtils.isAcceptedFormat(text)) {
            return null;
        }
        try {
            return GameTimeUtils.parseDuration(text);
        } catch (IllegalArgumentException rejected) {
            return null;
        }
    }

    private static String restoreColon(String ocrText) {
        String compact = ocrText.replaceAll("\\s+", "").toLowerCase(Locale.ROOT);
        for (Pattern pattern : new Pattern[] {MISSING_FIRST_COLON, MISSING_SECOND_COLON}) {
            Matcher clock = pattern.matcher(compact);
            if (clock.matches()
                    && Integer.parseInt(clock.group(2)) < 24
                    && Integer.parseInt(clock.group(3)) < 60
                    && Integer.parseInt(clock.group(4)) < 60) {
                return clock.group(1) + clock.group(2) + ":" + clock.group(3) + ":" + clock.group(4);
            }
        }
        return null;
    }

    /** True when the text carries at least a full {@code HH:mm:ss} worth of digits. */
    static boolean looksLikeTimer(String ocrText) {
        return ocrText != null && ocrText.replaceAll("\\D", "").length() >= CLOCK_DIGITS;
    }
}
