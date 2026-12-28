package dev.frostguard.tasks.city;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.city.ConstructionBlockerRegistry.Consumer;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Busy training camp opened by the construction guide. A positive needs a camp
 * title, a full clock on that building, and no upgrade control. A troop word
 * reserves that camp. The word camp alone reserves all three. The September 2026
 * frame read LancerCamp and 07:41:01, so two matches stay unknown.
 */
final class TrainingCampBusyRead {

    static final AreaData CLOCK_AREA = new AreaData(new PointData(300, 640), new PointData(470, 700));

    private static final Set<Consumer> ALL_CAMPS = EnumSet.of(
            Consumer.INFANTRY, Consumer.LANCER, Consumer.MARKSMAN);

    /** Hours may pass 23. Minutes and seconds stay within a clock face. */
    private static final Pattern FULL_CLOCK = Pattern.compile("(\\d{2}):([0-5]\\d):([0-5]\\d)");

    private static final Pattern COUNTDOWN =
            Pattern.compile("(?:(\\d{1,2})d\\s?)?([01]\\d|2[0-3]):([0-5]\\d):([0-5]\\d)");
    private static final Pattern MISSING_DAY_COUNT = Pattern.compile("d\\s?\\d{2}:\\d{2}:\\d{2}");

    static final int UNREAD_COUNTDOWN_RETRY_MINUTES = 5;

    record Decision(Set<Consumer> camps, Duration remaining) {
    }

    private TrainingCampBusyRead() {
    }

    static Decision positive(String buildingName, String clockText, boolean upgradeControlPresent) {
        if (upgradeControlPresent) {
            return null;
        }
        Set<Consumer> camps = campsFromTitle(buildingName);
        Duration remaining = countdown(clockText);
        if (camps.isEmpty() || remaining == null) {
            return null;
        }
        return new Decision(camps, remaining);
    }

    static Set<Consumer> campsFromTitle(String buildingName) {
        Consumer troop = UpgradeBuildingsRoutine.identifyTrainingConsumer(buildingName);
        if (troop != null) {
            return EnumSet.of(troop);
        }
        String letters = buildingName == null
                ? ""
                : buildingName.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return letters.contains("camp") ? EnumSet.copyOf(ALL_CAMPS) : EnumSet.noneOf(Consumer.class);
    }

    static Duration fullClock(String text) {
        if (text == null) {
            return null;
        }
        Matcher match = FULL_CLOCK.matcher(text.trim());
        if (!match.matches()) {
            return null;
        }
        return clock(match);
    }

    /**
     * A complete {@code HH:MM:SS} or {@code NdHH:MM:SS} countdown. Partial reads such as
     * {@code d14:56:22} or {@code 4405:24:54} are rejected because they hide the day count.
     */
    static Duration countdown(String text) {
        if (text == null) {
            return null;
        }
        Matcher match = COUNTDOWN.matcher(text.trim());
        if (!match.matches()) {
            return null;
        }
        long days = match.group(1) == null ? 0 : Long.parseLong(match.group(1));
        return Duration.ofDays(days)
                .plusHours(Long.parseLong(match.group(2)))
                .plusMinutes(Long.parseLong(match.group(3)))
                .plusSeconds(Long.parseLong(match.group(4)));
    }

    static boolean missesDayCount(String text) {
        return text != null && MISSING_DAY_COUNT.matcher(text.trim()).matches();
    }

    /**
     * The march-timer reader drops a lone leading 1. The day-duration reader sees it as
     * {@code I} or {@code l}, but sometimes doubles it, so only a single leading one
     * followed by the same clock is accepted.
     */
    static String withRecoveredDay(String primary, String dayRead) {
        if (!missesDayCount(primary) || dayRead == null) {
            return primary;
        }
        String clock = primary.trim();
        String second = dayRead.trim();
        if (second.length() == clock.length() + 1 && second.endsWith(clock)
                && "1Il".indexOf(second.charAt(0)) >= 0) {
            return "1" + clock;
        }
        return primary;
    }

    /**
     * A busy building cannot be upgraded until its countdown ends. An unreadable
     * countdown waits a short interval instead of tapping Finish or Speedup.
     */
    static LocalDateTime retryAt(LocalDateTime now, String clockText) {
        Duration remaining = countdown(clockText);
        return remaining == null ? now.plusMinutes(UNREAD_COUNTDOWN_RETRY_MINUTES) : now.plus(remaining);
    }

    private static Duration clock(Matcher match) {
        return Duration.ofHours(Long.parseLong(match.group(1)))
                .plusMinutes(Long.parseLong(match.group(2)))
                .plusSeconds(Long.parseLong(match.group(3)));
    }
}
