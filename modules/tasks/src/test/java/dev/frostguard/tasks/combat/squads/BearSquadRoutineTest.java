package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.combat.squads.BearSquadPlan.Squad;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.Result;
import dev.frostguard.tasks.combat.squads.BearSquadVisit.Saved;

class BearSquadRoutineTest {

    private static final Result FAILED = new Result(List.of(), "the squad size could not be read");

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void staysOffUntilTheOperatorEnablesIt() {
        assertEquals("false", ConfigurationKeyEnum.BEAR_SQUADS_ENABLED_BOOL.getDefaultValue());
    }

    @Test
    void waitsForTheConfiguredDaysOnlyAfterACheckedBuild() {
        TestRoutine routine = new TestRoutine();
        LocalDateTime before = LocalDateTime.now();

        routine.finish(new Result(List.of(new Saved(new Squad(1, List.of(BearHero.MIA)), 100)), null));

        assertNextRun(routine, before.plusDays(7));
        assertEquals(0, routine.snapshots);
    }

    @Test
    void anUnfinishedBuildRetriesSoonThenLessOften() {
        TestRoutine routine = new TestRoutine();

        LocalDateTime before = LocalDateTime.now();
        routine.finish(FAILED);
        assertNextRun(routine, before.plusMinutes(BearSquadRoutine.FIRST_RETRY_MINUTES));

        before = LocalDateTime.now();
        routine.finish(FAILED);
        assertNextRun(routine, before.plusMinutes(BearSquadRoutine.NEXT_RETRY_MINUTES));
        assertEquals(2, routine.snapshots);
    }

    @Test
    void doesNotStartShortlyBeforeTheTrap() {
        LocalDateTime now = LocalDateTime.of(2030, 1, 1, 12, 0);

        assertEquals(Optional.empty(), BearSquadRoutine.afterTrap(now.plusMinutes(31), now, 15));
        assertEquals(Optional.of(now.plusMinutes(75)), BearSquadRoutine.afterTrap(now.plusMinutes(30), now, 15));
        assertEquals(Optional.of(now.plusMinutes(40)), BearSquadRoutine.afterTrap(now.minusMinutes(5), now, 15));
    }

    private static void assertNextRun(TestRoutine routine, LocalDateTime expected) {
        assertFalse(routine.scheduledTime().isBefore(expected));
        assertTrue(routine.scheduledTime().isBefore(expected.plusMinutes(2)));
    }

    private static final class TestRoutine extends BearSquadRoutine {
        private int snapshots;

        private TestRoutine() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.BEAR_SQUADS);
        }

        @Override
        String snapshot() {
            snapshots++;
            return super.snapshot();
        }

        private LocalDateTime scheduledTime() {
            return scheduledTime;
        }
    }
}
