package dev.frostguard.tasks.pets;

import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.api.domain.MarchSlotStatus;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PetSkillsMarchWaitTest {

    @Test
    void waitsForTheSoonestWildernessMarchInsteadOfRetryingImmediately() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 13, 13, 53);
        List<MarchSlotState> slots = List.of(
                gathering(1, Duration.ofDays(1).plusHours(3).plusMinutes(25).plusSeconds(57)),
                gathering(2, Duration.ofDays(1).plusHours(2).plusMinutes(4).plusSeconds(33)),
                occupiedWithoutTime(3));

        assertEquals(now.plusDays(1).plusHours(2).plusMinutes(9).plusSeconds(33),
                PetSkillsRoutine.nextGatheringCheck(slots, now));
    }

    @Test
    void retriesInFiveMinutesWhenNoMarchTimeWasRead() {
        LocalDateTime now = LocalDateTime.of(2026, 11, 13, 13, 53);

        assertEquals(now.plusMinutes(5),
                PetSkillsRoutine.nextGatheringCheck(List.of(occupiedWithoutTime(1)), now));
        assertEquals(now.plusMinutes(5),
                PetSkillsRoutine.nextGatheringCheck(List.of(), now));
    }

    private static MarchSlotState gathering(int slot, Duration countdown) {
        return new MarchSlotState(slot, MarchSlotStatus.GATHERING, countdown);
    }

    private static MarchSlotState occupiedWithoutTime(int slot) {
        return new MarchSlotState(slot, MarchSlotStatus.BUSY_UNKNOWN, null);
    }
}
