package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.time.LocalDateTime;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class AutojoinActivationPolicyTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 30, 3, 11);

    @Test
    void activatesRightAfterIntelWhenTheNextIntelIsAnHourAway() {
        assertEquals(Optional.empty(), postpone(NOW.plusMinutes(60), false));
        assertEquals(Optional.empty(), postpone(NOW.plusMinutes(6), false));
    }

    @Test
    void activatesWhenNoTaskWillTurnItOff() {
        assertEquals(Optional.empty(), AutojoinActivationPolicy.postponeUntil(Optional.empty(), NOW, false));
    }

    @Test
    void waitsForATaskThatIsAboutToTurnItOff() {
        assertEquals(Optional.of(NOW.plusMinutes(8)), postpone(NOW.plusMinutes(3), false));
        assertEquals(Optional.of(NOW.plusMinutes(5)), postpone(NOW.minusMinutes(20), false));
    }

    @Test
    void aTaskThatKeepsRetryingCannotKeepItOff() {
        assertEquals(Optional.empty(), postpone(NOW.plusMinutes(3), true));
        assertEquals(Optional.empty(), postpone(NOW.minusMinutes(20), true));
    }

    private static Optional<LocalDateTime> postpone(LocalDateTime resetTaskDue, boolean alreadyPostponed) {
        return AutojoinActivationPolicy.postponeUntil(Optional.of(resetTaskDue), NOW, alreadyPostponed);
    }
}
