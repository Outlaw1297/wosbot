package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class TundraTruckScheduleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 18, 0, 0);

    @Test
    void parsesResetInCountdown() {
        assertEquals(NOW.plusHours(19).plusMinutes(50).plusSeconds(12),
                TundraTruckSchedule.parseResetIn("Reset in 19:50:12", NOW));
        assertEquals(NOW.plusHours(3).plusMinutes(5),
                TundraTruckSchedule.parseResetIn("reset in 03:05:00", NOW));
    }

    @Test
    void rejectsMissingOrJunkResetLines() {
        assertNull(TundraTruckSchedule.parseResetIn(null, NOW));
        assertNull(TundraTruckSchedule.parseResetIn("", NOW));
        assertNull(TundraTruckSchedule.parseResetIn("Remaining Departures: 0/4", NOW));
        assertNull(TundraTruckSchedule.parseResetIn("Reset in", NOW));
    }
}
