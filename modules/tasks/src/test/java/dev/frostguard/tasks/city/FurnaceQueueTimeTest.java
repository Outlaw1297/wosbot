package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class FurnaceQueueTimeTest {

    @Test
    void aColonTimerAndIdleAreReadableQueueStates() {
        assertTrue(PrioritiseFurnaceRoutine.queueTimeReadable("15:37:06"));
        assertTrue(PrioritiseFurnaceRoutine.queueTimeReadable("1d 03:25:57"));
        assertFalse(PrioritiseFurnaceRoutine.queueTimeReadable("Idle"));
        assertFalse(PrioritiseFurnaceRoutine.queueTimeReadable(""));
    }
}
