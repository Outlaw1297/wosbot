package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.vision.convert.GameTimeUtils;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class WarAcademyUnlockedPolicyTest {

    @Test
    void defersToNextUtcResetWithoutErrorsWhenWarAcademyIsNotUnlocked() {
        ProbeWarAcademyRoutine routine = new ProbeWarAcademyRoutine(WarAcademyRoutine.NavigationOutcome.NOT_UNLOCKED);

        routine.execute();

        assertEquals(GameTimeUtils.dailyResetTime(), routine.rescheduledAt);
        assertTrue(routine.warnings.isEmpty(), "Expected no warnings when War Academy is not unlocked");
        assertTrue(routine.errors.isEmpty(), "Expected no errors when War Academy is not unlocked");
        assertTrue(routine.infos.stream().anyMatch(m -> m.contains("not unlocked")),
                "Expected info log explaining War Academy is not unlocked");
    }

    @Test
    void retriesInFiveMinutesWithWarningWhenNavigationFails() {
        LocalDateTime before = LocalDateTime.now();
        ProbeWarAcademyRoutine routine = new ProbeWarAcademyRoutine(WarAcademyRoutine.NavigationOutcome.FAILED);

        routine.execute();

        assertTrue(routine.rescheduledAt.isAfter(before.plusMinutes(4)));
        assertTrue(routine.rescheduledAt.isBefore(LocalDateTime.now().plusMinutes(6)));
        assertEquals(1, routine.warnings.size());
    }

    private static final class ProbeWarAcademyRoutine extends WarAcademyRoutine {
        private final NavigationOutcome outcome;
        private LocalDateTime rescheduledAt;
        private final List<String> infos = new ArrayList<>();
        private final List<String> warnings = new ArrayList<>();
        private final List<String> errors = new ArrayList<>();

        private ProbeWarAcademyRoutine(NavigationOutcome outcome) {
            super(new AccountDescriptor(1L, "WarAcademyTest", "1", true, 1L, 30L),
                    TpDailyTaskEnum.WAR_ACADEMY);
            this.outcome = outcome;
        }

        @Override
        NavigationOutcome reachWarAcademy() {
            return outcome;
        }

        @Override
        public void reschedule(LocalDateTime nextExecutionTime) {
            this.rescheduledAt = nextExecutionTime;
        }

        @Override
        public void logInfo(String message) {
            infos.add(message);
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }

        @Override
        public void logError(String message) {
            errors.add(message);
        }
    }
}
