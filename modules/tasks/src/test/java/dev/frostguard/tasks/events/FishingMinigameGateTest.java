package dev.frostguard.tasks.events;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;

class FishingMinigameGateTest {
    @Test
    void freshCastHoldsThroughTheObservedDiveBeforeTracking() {
        assertEquals(FishingMinigameGate.Action.HOLD,
                FishingMinigameGate.afterCast(2_999, true, true));
        assertEquals(FishingMinigameGate.Action.PLAY,
                FishingMinigameGate.afterCast(FishingMinigameGate.OPENING_HOLD_MS, true, true));
        assertEquals(FishingMinigameGate.Action.HOLD,
                FishingMinigameGate.afterCast(4_000, true, false));
        assertEquals(FishingMinigameGate.Action.HOLD,
                FishingMinigameGate.afterCast(4_000, false, false));
    }
}
