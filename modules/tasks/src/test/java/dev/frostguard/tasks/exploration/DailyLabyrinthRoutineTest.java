package dev.frostguard.tasks.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class DailyLabyrinthRoutineTest {

    @Test
    void stageSearchContinuesUntilTheChallengeControlsAppear() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = 3;

        assertTrue(routine.waitForOpenedStage());

        assertEquals(3, routine.attempts);
        assertEquals(2000, routine.slept);
        assertEquals(1, routine.waitNotes);
    }

    @Test
    void stageSearchStopsAfterTheOpenBudgetWhenTheStageNeverArrives() {
        StageProbe routine = new StageProbe();
        routine.visibleOnAttempt = Integer.MAX_VALUE;

        assertFalse(routine.waitForOpenedStage());

        assertEquals(8000, routine.slept);
        assertEquals(9, routine.attempts);
        assertEquals(1, routine.waitNotes);
    }

    private static final class StageProbe extends DailyLabyrinthRoutine {
        private int visibleOnAttempt = 1;
        private int attempts;
        private int slept;
        private int waitNotes;

        private StageProbe() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L),
                    TpDailyTaskEnum.LABYRINTH);
        }

        @Override
        boolean stageControlsVisible() {
            attempts++;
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
