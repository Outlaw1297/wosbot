package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class ProfileActiveHoursTest {

    // 2026-12-21 is a Monday; 2026-12-26 is a Saturday.
    private static final LocalDateTime MONDAY_0300 = LocalDateTime.of(2026, 12, 21, 3, 0);

    @Test
    void blankWindowsDoNotRestrictTheProfile() {
        ProfileActiveHours hours = ProfileActiveHours.of("", " ");

        assertFalse(hours.isRestricted());
        assertEquals(Optional.empty(), hours.nextOpening(MONDAY_0300));
    }

    @Test
    void beforeTheWeekdayWindowOpensTheNextRunIsTheOpeningTime() {
        ProfileActiveHours hours = ProfileActiveHours.of("08:00-23:00", "");

        assertEquals(Optional.of(LocalDateTime.of(2026, 12, 21, 8, 0)), hours.nextOpening(MONDAY_0300));
        assertTrue(hours.allows(LocalDateTime.of(2026, 12, 21, 8, 0)));
        assertTrue(hours.allows(LocalDateTime.of(2026, 12, 21, 22, 59)));
    }

    @Test
    void afterTheWeekdayWindowClosesTheNextRunIsTomorrowsOpening() {
        ProfileActiveHours hours = ProfileActiveHours.of("08:00-23:00", "");

        assertEquals(Optional.of(LocalDateTime.of(2026, 12, 22, 8, 0)),
                hours.nextOpening(LocalDateTime.of(2026, 12, 21, 23, 0)));
    }

    @Test
    void fridayNightRollsIntoTheWeekendWindow() {
        ProfileActiveHours hours = ProfileActiveHours.of("08:00-23:00", "10:00-02:00");

        assertEquals(Optional.of(LocalDateTime.of(2026, 12, 26, 10, 0)),
                hours.nextOpening(LocalDateTime.of(2026, 12, 25, 23, 30)));
    }

    @Test
    void overnightWindowBelongsToTheDayItStartsOn() {
        ProfileActiveHours hours = ProfileActiveHours.of("08:00-23:00", "10:00-02:00");

        // Saturday's window runs into Sunday 01:30.
        assertTrue(hours.allows(LocalDateTime.of(2026, 12, 27, 1, 30)));
        // Sunday's window runs into Monday 01:30, even though Monday uses the weekday window.
        assertTrue(hours.allows(LocalDateTime.of(2026, 12, 28, 1, 30)));
        assertEquals(Optional.of(LocalDateTime.of(2026, 12, 28, 8, 0)),
                hours.nextOpening(LocalDateTime.of(2026, 12, 28, 2, 0)));
    }

    @Test
    void blankWeekendAllowsTheWholeWeekendDay() {
        ProfileActiveHours hours = ProfileActiveHours.of("08:00-23:00", "");

        assertTrue(hours.allows(LocalDateTime.of(2026, 12, 26, 3, 0)));
        assertEquals(Optional.of(LocalDateTime.of(2026, 12, 26, 0, 0)),
                hours.nextOpening(LocalDateTime.of(2026, 12, 25, 23, 30)));
    }

    @Test
    void invalidWindowIsReportedAndRestrictsNothing() {
        assertTrue(ProfileActiveHours.validate("8-23").isPresent());
        assertTrue(ProfileActiveHours.validate("08:00-08:00").isPresent());
        assertTrue(ProfileActiveHours.validate("24:00-06:00").isPresent());
        assertEquals(Optional.empty(), ProfileActiveHours.validate("8:00-23:30"));
        assertEquals(Optional.empty(), ProfileActiveHours.validate(""));

        assertFalse(ProfileActiveHours.of("8-23", "nonsense").isRestricted());
    }
}
