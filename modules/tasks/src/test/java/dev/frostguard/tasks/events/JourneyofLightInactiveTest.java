package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.helper.NavigationHelper.DealsDestinationResult;

class JourneyofLightInactiveTest {

    private static final LocalDateTime NEXT_RESET = LocalDateTime.of(2026, 11, 10, 16, 0);

    @Test
    void absentTabAfterTheStripScrollWaitsUntilResetWithoutPausing() {
        InactiveProbe routine = new InactiveProbe(DealsDestinationResult.TAB_ABSENT);

        routine.execute();

        assertTrue(routine.warnings.isEmpty());
        assertEquals(List.of(NEXT_RESET), routine.scheduledTimes);
        assertTrue(routine.infoContains("is not active"));
        assertTrue(routine.infoContains("after scrolling"));
        assertTrue(routine.infoContains("Next check at 10-11-2026 16:00:00"));
        assertFalse(routine.infoContains("event has ended"));
    }

    private static final class InactiveProbe extends JourneyofLightRoutine {
        private final DealsDestinationResult destination;
        private final List<LocalDateTime> scheduledTimes = new ArrayList<>();
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();

        private InactiveProbe(DealsDestinationResult destination) {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L),
                    TpDailyTaskEnum.EVENT_JOURNEY_OF_LIGHT);
            this.destination = destination;
        }

        @Override
        DealsDestinationResult locateJourneyOfLight() {
            return destination;
        }

        @Override
        LocalDateTime inactiveRecheck() {
            return NEXT_RESET;
        }

        @Override
        public void reschedule(LocalDateTime rescheduledTime) {
            scheduledTimes.add(rescheduledTime);
        }

        @Override
        public void logInfo(String message) {
            infos.add(message);
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }

        private boolean infoContains(String text) {
            return infos.stream().anyMatch(message -> message.contains(text));
        }
    }
}
