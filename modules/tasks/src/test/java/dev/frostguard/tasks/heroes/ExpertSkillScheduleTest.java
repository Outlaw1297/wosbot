package dev.frostguard.tasks.heroes;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ExpertSkillScheduleTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 7, 18, 30);

    @Test
    void emptyExpertListParksSixHours() {
        assertEquals(NOW.plusHours(6), ExpertSkillSchedule.emptyListPark(NOW));
    }

    @Test
    void visitWithNothingTrainedParksOneHour() {
        assertEquals(NOW.plusHours(1), ExpertSkillSchedule.nothingTrainedPark(NOW));
    }
}
