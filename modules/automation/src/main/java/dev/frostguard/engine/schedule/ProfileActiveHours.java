package dev.frostguard.engine.schedule;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.format.ResolverStyle;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/**
 * A profile's allowed run hours in PC local time: one window for windows that
 * start Monday to Friday and one for windows that start on Saturday or Sunday.
 *
 * <p>A window is written {@code HH:mm-HH:mm}. An end at or before the start
 * crosses midnight and belongs to the day it starts on, so a Friday
 * {@code 22:00-02:00} window still allows Saturday 01:00. A blank window
 * allows that whole day. A value that cannot be parsed restricts nothing, so a
 * bad setting never silently stops a profile.</p>
 */
public final class ProfileActiveHours {

    private static final Pattern WINDOW = Pattern.compile("^\\s*(\\d{1,2}:\\d{2})\\s*-\\s*(\\d{1,2}:\\d{2})\\s*$");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("H:mm")
            .withResolverStyle(ResolverStyle.STRICT);
    private static final ProfileActiveHours UNRESTRICTED = new ProfileActiveHours(null, null);

    private final Window weekday;
    private final Window weekend;

    private ProfileActiveHours(Window weekday, Window weekend) {
        this.weekday = weekday;
        this.weekend = weekend;
    }

    public static ProfileActiveHours of(AccountDescriptor profile) {
        if (profile == null) {
            return UNRESTRICTED;
        }
        return of(profile.getConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING, String.class),
                profile.getConfig(ConfigurationKeyEnum.ACTIVE_HOURS_WEEKEND_STRING, String.class));
    }

    public static ProfileActiveHours of(String weekdayWindow, String weekendWindow) {
        Window weekday = parse(weekdayWindow).orElse(null);
        Window weekend = parse(weekendWindow).orElse(null);
        if (weekday == null && weekend == null) {
            return UNRESTRICTED;
        }
        return new ProfileActiveHours(weekday, weekend);
    }

    /** Returns an error message for an invalid window, or empty when it is blank or valid. */
    public static Optional<String> validate(String window) {
        if (window == null || window.isBlank()) {
            return Optional.empty();
        }
        if (!WINDOW.matcher(window).matches()) {
            return Optional.of("Use HH:mm-HH:mm, for example 08:00-23:00, or leave blank for all day.");
        }
        return parse(window).isPresent()
                ? Optional.empty()
                : Optional.of("Start and end must be different valid times between 00:00 and 23:59.");
    }

    public boolean isRestricted() {
        return weekday != null || weekend != null;
    }

    public boolean allows(LocalDateTime now) {
        return nextOpening(now).isEmpty();
    }

    /**
     * Returns when the profile may next start work, or empty when {@code now}
     * is inside its hours.
     */
    public Optional<LocalDateTime> nextOpening(LocalDateTime now) {
        if (!isRestricted()) {
            return Optional.empty();
        }
        LocalDate today = now.toLocalDate();
        for (LocalDate day = today.minusDays(1); !day.isAfter(today); day = day.plusDays(1)) {
            if (!now.isBefore(start(day)) && now.isBefore(end(day))) {
                return Optional.empty();
            }
        }
        for (LocalDate day = today; ; day = day.plusDays(1)) {
            LocalDateTime start = start(day);
            if (start.isAfter(now)) {
                return Optional.of(start);
            }
        }
    }

    public String describe() {
        return "weekdays " + describe(weekday) + ", weekends " + describe(weekend);
    }

    private LocalDateTime start(LocalDate day) {
        Window window = windowFor(day);
        return window == null ? day.atStartOfDay() : day.atTime(window.start());
    }

    private LocalDateTime end(LocalDate day) {
        Window window = windowFor(day);
        if (window == null) {
            return day.plusDays(1).atStartOfDay();
        }
        LocalDate endDay = window.end().isAfter(window.start()) ? day : day.plusDays(1);
        return endDay.atTime(window.end());
    }

    private Window windowFor(LocalDate day) {
        DayOfWeek dow = day.getDayOfWeek();
        return dow == DayOfWeek.SATURDAY || dow == DayOfWeek.SUNDAY ? weekend : weekday;
    }

    private static String describe(Window window) {
        return window == null ? "all day" : window.start() + "-" + window.end();
    }

    private static Optional<Window> parse(String text) {
        if (text == null) {
            return Optional.empty();
        }
        Matcher matcher = WINDOW.matcher(text);
        if (!matcher.matches()) {
            return Optional.empty();
        }
        try {
            LocalTime start = LocalTime.parse(matcher.group(1), CLOCK);
            LocalTime end = LocalTime.parse(matcher.group(2), CLOCK);
            return start.equals(end) ? Optional.empty() : Optional.of(new Window(start, end));
        } catch (DateTimeParseException invalid) {
            return Optional.empty();
        }
    }

    private record Window(LocalTime start, LocalTime end) {
    }
}
