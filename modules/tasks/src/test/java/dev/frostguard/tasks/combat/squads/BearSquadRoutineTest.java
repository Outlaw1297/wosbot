package dev.frostguard.tasks.combat.squads;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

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

    private static final Result BUILT = built(1, 2);

    private static Result built(Integer... formations) {
        return new Result(Stream.of(formations).map(formation -> new Saved(
                new Squad(formation, List.of(BearHero.MIA)), 100)).toList(), null);
    }

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void staysOffUntilTheOperatorEnablesIt() {
        assertEquals("false", ConfigurationKeyEnum.BEAR_SQUADS_ENABLED_BOOL.getDefaultValue());
    }

    @Test
    void turnsItselfOffAfterACheckedBuildWhenItRunsOnce() {
        TestRoutine routine = new TestRoutine();

        routine.finish(FAILED);
        assertTrue(routine.isRecurring());
        assertEquals(List.of(), routine.stored);

        routine.finish(BUILT);
        assertFalse(routine.isRecurring());
        assertEquals("BEAR_SQUADS_ENABLED_BOOL=false", routine.stored.get(routine.stored.size() - 1));
    }

    @Test
    void theBearTrapOnlyUsesFormationsThatWereBuilt() {
        TestRoutine routine = new TestRoutine();
        routine.getProfile().setConfig(ConfigurationKeyEnum.BEAR_SQUADS_REPEAT_BOOL, "true");

        routine.finish(built(1, 2, 3, 5));
        assertEquals(List.of("BEAR_TRAP_RALLY_FLAG_INT=1", "BEAR_TRAP_JOIN_FLAG_INT=2,3,5"), routine.stored);

        routine.stored.clear();
        routine.finish(built(1));
        assertEquals(List.of("BEAR_TRAP_RALLY_FLAG_INT=1"), routine.stored);
    }

    @Test
    void anUnfinishedBuildHandsOverItsCheckedFormationsAndRetries() {
        TestRoutine routine = new TestRoutine();
        LocalDateTime before = LocalDateTime.now();

        routine.finish(new Result(built(1, 2, 3).saved(), "formation 4: failed", List.of(4, 5)));

        assertEquals(List.of("BEAR_TRAP_RALLY_FLAG_INT=1", "BEAR_TRAP_JOIN_FLAG_INT=2,3"), routine.stored);
        assertTrue(routine.isRecurring());
        assertNextRun(routine, before.plusMinutes(BearSquadRoutine.FIRST_RETRY_MINUTES));
    }

    @Test
    void anUnfinishedRebuildKeepsFormationsItDidNotReach() {
        TestRoutine routine = new TestRoutine();
        routine.getProfile().setConfig(ConfigurationKeyEnum.BEAR_TRAP_JOIN_FLAG_INT, "2,3,4,5,7");

        routine.finish(new Result(built(1, 2).saved(), "formation 3: failed", List.of(3, 4, 5, 6)));
        assertEquals("BEAR_TRAP_JOIN_FLAG_INT=2,3,4,5", routine.stored.get(1));

        routine.stored.clear();
        routine.finish(new Result(built(1).saved(), "formation 2: failed", List.of(2, 3)));
        assertEquals(List.of("BEAR_TRAP_RALLY_FLAG_INT=1"), routine.stored);
    }

    @Test
    void waitsForTheConfiguredDaysOnlyAfterACheckedBuild() {
        TestRoutine routine = new TestRoutine();
        routine.getProfile().setConfig(ConfigurationKeyEnum.BEAR_SQUADS_REPEAT_BOOL, "true");
        LocalDateTime before = LocalDateTime.now();

        routine.finish(BUILT);

        assertNextRun(routine, before.plusDays(7));
        assertEquals(0, routine.snapshots);
        assertFalse(routine.stored.contains("BEAR_SQUADS_ENABLED_BOOL=false"));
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
        private final List<String> stored = new ArrayList<>();

        private TestRoutine() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.BEAR_SQUADS);
        }

        @Override
        boolean write(ConfigurationKeyEnum key, Object value) {
            stored.add(key.name() + "=" + value);
            return true;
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
