package dev.frostguard.tasks.combat.arrows;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.combat.arrows.TrapArrowVisit.Result;

class TrapArrowRoutineTest {

    private static final Result GIVEN = new Result(65, 0, null);
    private static final Result FAILED = new Result(0, 65, "the arrows did not go down");

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void staysOffUntilTheOperatorEnablesIt() {
        assertEquals("false", ConfigurationKeyEnum.BEAR_TRAP_DONATE_ARROWS_BOOL.getDefaultValue());
    }

    @Test
    void startsWithTheConfiguredTrap() {
        TestRoutine routine = new TestRoutine();
        assertEquals(1, routine.firstTrap());

        routine.getProfile().setConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, "2");
        assertEquals(2, routine.firstTrap());
    }

    @Test
    void looksAgainAfterSixHoursWithoutASnapshot() {
        TestRoutine routine = new TestRoutine();

        routine.finish(GIVEN);

        assertNextRunIn(routine, Duration.ofHours(TrapArrowRoutine.CHECK_HOURS));
        assertEquals(0, routine.snapshots);
    }

    @Test
    void aFailedVisitRetriesSoonOnceAndThenAtTheNormalTime() {
        TestRoutine routine = new TestRoutine();

        routine.finish(FAILED);
        assertNextRunIn(routine, Duration.ofMinutes(TrapArrowRoutine.FIRST_RETRY_MINUTES));
        routine.finish(FAILED);
        assertNextRunIn(routine, Duration.ofHours(TrapArrowRoutine.CHECK_HOURS));
        assertEquals(2, routine.snapshots);

        routine.finish(GIVEN);
        routine.finish(FAILED);
        assertNextRunIn(routine, Duration.ofMinutes(TrapArrowRoutine.FIRST_RETRY_MINUTES));
    }

    @Test
    void doesNotCountAsDailyMissionProgress() {
        TestRoutine routine = new TestRoutine();
        routine.finish(FAILED);

        assertFalse(routine.provideDailyMissionProgress());
    }

    private static void assertNextRunIn(TestRoutine routine, Duration wait) {
        Duration difference = Duration.between(LocalDateTime.now().plus(wait), routine.getScheduled()).abs();
        assertTrue(difference.compareTo(Duration.ofSeconds(5)) < 0, routine.getScheduled().toString());
    }

    private static final class TestRoutine extends TrapArrowRoutine {

        private int snapshots;

        private TestRoutine() {
            super(new AccountDescriptor(1L, "test", "0", true, 0L, 0L), TpDailyTaskEnum.BEAR_TRAP_ARROWS);
        }

        @Override
        String snapshot() {
            snapshots++;
            return "snapshot=test";
        }
    }
}
