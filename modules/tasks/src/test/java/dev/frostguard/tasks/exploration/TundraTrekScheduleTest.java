package dev.frostguard.tasks.exploration;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TundraTrekScheduleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 18, 30);

    @Test
    void absentDailyRowParksSixHours() {
        assertEquals(NOW.plusHours(6), TundraTrekSchedule.absentRowPark(NOW));
    }

    @Test
    void idleAndAutoUnavailableParksSixHours() {
        assertEquals(NOW.plusHours(6), TundraTrekSchedule.controlsUnavailablePark(NOW));
    }

    @Test
    void foundRowThatDidNotOpenRetriesInTenMinutes() {
        assertEquals(NOW.plusMinutes(10), TundraTrekSchedule.openFailedRetry(NOW));
    }
}
