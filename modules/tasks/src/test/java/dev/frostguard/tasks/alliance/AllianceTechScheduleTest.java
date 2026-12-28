package dev.frostguard.tasks.alliance;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AllianceTechScheduleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 18, 30);

    @Test
    void thumbsAbsentAfterFullScanParksSixHours() {
        assertEquals(NOW.plusHours(6), AllianceTechSchedule.thumbsAbsentPark(NOW));
    }

    @Test
    void incompleteScanRetriesInAnHour() {
        assertEquals(NOW.plusHours(1), AllianceTechSchedule.incompleteScanRetry(NOW));
    }

    @Test
    void navFailureRetriesInTenMinutes() {
        assertEquals(NOW.plusMinutes(10), AllianceTechSchedule.navFailedRetry(NOW));
    }
}
