package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.PointData;

class DailyLabyrinthRoutineTest {

    private static final PointData DUNGEON = new PointData(461, 336);

    @Test
    void retapsTheNameplateOnceWhileTheOverviewIsStillShown() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = Integer.MAX_VALUE;
        PointData shown = new PointData(462, 337);
        routine.overview = List.of(new PointData(303, 1065), shown);

        assertFalse(routine.waitForOpenedStage(DUNGEON));

        assertEquals(List.of(shown), routine.taps);
    }

    @Test
    void opensTheStageAfterTheRetap() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = 4;
        routine.overview = List.of(DUNGEON);

        assertTrue(routine.waitForOpenedStage(DUNGEON));

        assertEquals(List.of(DUNGEON), routine.taps);
    }

    @Test
    void doesNotRetapOnceTheOverviewIsGone() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = Integer.MAX_VALUE;

        assertFalse(routine.waitForOpenedStage(DUNGEON));

        assertEquals(List.of(), routine.taps);
    }

    @Test
    void stageSearchContinuesUntilTheChallengeControlsAppear() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = 3;

        assertTrue(routine.waitForOpenedStage(DUNGEON));

        assertEquals(3, routine.attempts);
        assertEquals(2000, routine.slept);
        assertEquals(1, routine.waitNotes);
    }

    @Test
    void stageSearchStopsAfterTheOpenBudgetWhenTheStageNeverArrives() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = Integer.MAX_VALUE;

        assertFalse(routine.waitForOpenedStage(DUNGEON));

        assertEquals(8000, routine.slept);
        assertEquals(9, routine.attempts);
        assertEquals(1, routine.waitNotes);
    }

    @Test
    void failedChallengeIsNotRepeatedWithinTheSameVisit() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = Integer.MAX_VALUE;
        routine.failChallenge = true;

        assertFalse(routine.waitForOpenedStage(DUNGEON));

        assertEquals(1, routine.attempts);
        assertEquals(0, routine.slept);
    }

    @Test
    void overviewWithOnlyVisitedAreasHasNoNextTarget() {
        PointData visited = new PointData(461, 336);
        PointData other = new PointData(303, 1065);

        assertNull(DailyLabyrinthRoutine.unvisited(List.of(new PointData(462, 337)), List.of(visited)));
        assertEquals(other, DailyLabyrinthRoutine.unvisited(List.of(visited, other), List.of(visited)));
    }

    private static final class StageProbe extends DailyLabyrinthRoutine {
        private boolean failChallenge;
        private int visibleOnAttempt = 1;
        private int attempts;
        private int slept;
        private int waitNotes;
        private List<PointData> overview = List.of();
        private final List<PointData> taps = new ArrayList<>();

        @Override
        List<PointData> openDungeons() {
            return overview;
        }

        @Override
        void tapNameplate(PointData point) {
            taps.add(point);
        }

        private StageProbe() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L),
                    TpDailyTaskEnum.LABYRINTH);
        }

        @Override
        boolean stageControlsVisible() {
            attempts++;
            if (failChallenge) {
                challengeAttempted = true;
            }
            return attempts >= visibleOnAttempt;
        }

        @Override
        protected void sleepTask(long millis) {
            slept += (int) millis;
        }

        @Override
        public void logInfo(String message) {
            if (message.contains("not ready yet")) {
                waitNotes++;
            }
        }
    }
}
