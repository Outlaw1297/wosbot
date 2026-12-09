package dev.frostguard.tasks.pets;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;

import org.junit.jupiter.api.Test;

class LifeEssenceScheduleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 20, 0, 0);

    @Test
    void parksAbsentRowForSixHours() {
        assertEquals(NOW.plusHours(6), LifeEssenceSchedule.absentRowPark(NOW));
    }
}
