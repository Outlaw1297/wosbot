package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.Duration;
import org.junit.jupiter.api.Test;

class FurnaceQueueTimeTest {

    @Test
    void aColonTimerIsABusyQueueAndIdleIsNot() {
        assertEquals(Duration.ofHours(15).plusMinutes(37).plusSeconds(6),
                PrioritiseFurnaceRoutine.queueTimeRemaining("15:37:06"));
        assertEquals(Duration.ofDays(1).plusHours(3).plusMinutes(25).plusSeconds(57),
                PrioritiseFurnaceRoutine.queueTimeRemaining("1d 03:25:57"));
        assertNull(PrioritiseFurnaceRoutine.queueTimeRemaining("Idle"));
        assertNull(PrioritiseFurnaceRoutine.queueTimeRemaining(""));
    }

    @Test
    void aDroppedDayCountIsNotReadAsASameDayTimer() {
        // 15 Dec 2026: "1d 10:23:23" read as these by the old Furnace presets.
        assertNull(PrioritiseFurnaceRoutine.queueTimeRemaining("d10:23:23"));
        assertNull(PrioritiseFurnaceRoutine.queueTimeRemaining("d102323"));
        assertEquals(Duration.ofDays(1).plusHours(10).plusMinutes(23).plusSeconds(23),
                PrioritiseFurnaceRoutine.queueTimeRemaining("Id10:23:23"));
    }
}
