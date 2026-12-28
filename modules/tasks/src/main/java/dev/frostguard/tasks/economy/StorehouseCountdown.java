package dev.frostguard.tasks.economy;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Normalizes the Storehouse building countdown, which always shows hours, minutes, and seconds. */
final class StorehouseCountdown {

    private static final Pattern CLOCK = Pattern.compile("^(?:(\\d{1,2})d)?(\\d{2}):?(\\d{2}):?(\\d{2})$");

    private StorehouseCountdown() {
    }

    /** Returns {@code [Nd]HH:MM:SS}, or null when the text is not a complete countdown. */
    static String normalize(String text) {
        if (text == null) {
            return null;
        }
        String compact = text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "").replaceAll("^:+", "");
        Matcher clock = CLOCK.matcher(compact);
        if (!clock.matches()) {
            return null;
        }
        int hours = Integer.parseInt(clock.group(2));
        int minutes = Integer.parseInt(clock.group(3));
        int seconds = Integer.parseInt(clock.group(4));
        if (hours > 23 || minutes > 59 || seconds > 59) {
            return null;
        }
        String days = clock.group(1) == null ? "" : clock.group(1) + "d";
        return days + clock.group(2) + ":" + clock.group(3) + ":" + clock.group(4);
    }
}
