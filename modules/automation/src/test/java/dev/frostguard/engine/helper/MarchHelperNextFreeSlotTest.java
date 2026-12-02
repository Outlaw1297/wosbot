package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.api.domain.MarchSlotStatus;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class MarchHelperNextFreeSlotTest {

    @Test
    void anIdleRowIsAvailableNow() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 13, 13, 0);
        assertEquals(now, MarchHelper.nextFreeSlotAt(
                List.of(new MarchSlotState(1, MarchSlotStatus.IDLE, null)), now).orElseThrow());
    }

    @Test
    void aBusyRowWaitsForTheSoonestCountdownPlusFiveMinutes() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 13, 13, 0);
        LocalDateTime freeAt = MarchHelper.nextFreeSlotAt(List.of(
                new MarchSlotState(1, MarchSlotStatus.RETURNING, Duration.ofHours(3).plusMinutes(25)),
                new MarchSlotState(2, MarchSlotStatus.RETURNING, Duration.ofMinutes(40))), now).orElseThrow();
        assertEquals(now.plusMinutes(45), freeAt);
    }

    @Test
    void anUnreadRowDoesNotInventAOneMinuteRetry() {
        assertTrue(MarchHelper.nextFreeSlotAt(
                List.of(new MarchSlotState(1, MarchSlotStatus.BUSY_UNKNOWN, null)), LocalDateTime.now()).isEmpty());
    }
}
