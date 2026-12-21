package dev.frostguard.tasks.pets;

import java.time.Duration;
import java.util.regex.Pattern;

import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * Turns raw pet skill cooldown OCR into a validated timer.
 *
 * <p>Pet skill cooldowns are always shown as a full clock, with a day count
 * once they exceed a day ("1d 06:29:23"). A shorter read is a fragment of the
 * clock, not a timer: the two-line icon clock of a one-day Treasure cooldown
 * read as "5" or "30" and rescheduled the task every few seconds.
 */
final class PetSkillCooldownText {

    /*
     * The selected-skill detail line keeps the colon of its label, or reads it
     * as "0:", in front of the timer: ":22:59:55", "0:22:59:54", ":1402:51:47".
     * Every one of about 1,200 logged detail reads from 17-20 Dec 2026 had it.
     */
    private static final Pattern LABEL_RESIDUE = Pattern.compile("^[^0-9]*0?:(?=\\d+:\\d{2}:\\d{2}$)");
    private static final Pattern FULL_CLOCK = Pattern.compile("^(?:\\d+d)?\\d{1,4}:\\d{2}:\\d{2}$");

    private PetSkillCooldownText() {
    }

    static boolean isCooldown(String raw) {
        String clock = clean(raw);
        return clock != null
                && FULL_CLOCK.matcher(clock).matches()
                && GameTimeUtils.isAcceptedFormat(clock);
    }

    static Duration parse(String raw) {
        return GameTimeUtils.parseDuration(clean(raw));
    }

    private static String clean(String raw) {
        if (raw == null) {
            return null;
        }
        String compact = raw.replaceAll("\\s+", "").toLowerCase();
        return LABEL_RESIDUE.matcher(compact).replaceFirst("");
    }
}
