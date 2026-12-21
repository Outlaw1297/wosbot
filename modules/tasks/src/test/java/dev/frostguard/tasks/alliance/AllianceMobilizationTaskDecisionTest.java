package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.TaskDecision;
import org.junit.jupiter.api.Test;

import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.decideTask;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.isSameSlot;
import static dev.frostguard.tasks.alliance.AllianceMobilizationRoutine.shouldScan120Percent;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AllianceMobilizationTaskDecisionTest {

    @Test
    void refreshesAnUnrecognizedTaskInsteadOfLeavingItInTheSlot() {
        TaskDecision decision = decideTask(null, false, 900, 800, true, false, true);

        assertEquals(TaskDecision.REFRESH_UNRECOGNIZED, decision);
        assertTrue(decision.refreshes());
    }

    @Test
    void neverAcceptsAnUnrecognizedTaskEvenWhenItsPointsQualify() {
        for (boolean running : new boolean[] {false, true}) {
            for (boolean autoAccept : new boolean[] {false, true}) {
                TaskDecision decision = decideTask(null, true, 5_000, 0, true, running, autoAccept);
                assertEquals(TaskDecision.REFRESH_UNRECOGNIZED, decision,
                        "running=" + running + ", autoAccept=" + autoAccept);
            }
        }
    }

    @Test
    void keepsTheExistingRefreshReasonsForRecognizedTasks() {
        assertEquals(TaskDecision.REFRESH_BONUS_NOT_SELECTED,
                decideTask(null, false, 900, 800, false, false, true));
        assertEquals(TaskDecision.REFRESH_DISABLED,
                decideTask(TemplatesEnum.AM_BUY_PACKAGE, false, 900, 800, true, false, true));
        assertEquals(TaskDecision.REFRESH_LOW_POINTS,
                decideTask(TemplatesEnum.AM_TRAIN_TROOPS, true, 519, 520, true, false, true));
    }

    @Test
    void acceptsWaitsOrLeavesAnEnabledTaskThatMeetsItsMinimum() {
        assertEquals(TaskDecision.ACCEPT,
                decideTask(TemplatesEnum.AM_TRAIN_TROOPS, true, 520, 520, true, false, true));
        assertEquals(TaskDecision.WAIT_FOR_RUNNING_TASK,
                decideTask(TemplatesEnum.AM_TRAIN_TROOPS, true, 520, 520, true, true, true));
        assertEquals(TaskDecision.LEAVE_FOR_MANUAL_ACCEPT,
                decideTask(TemplatesEnum.AM_TRAIN_TROOPS, true, 520, 520, true, false, false));
        assertFalse(TaskDecision.ACCEPT.refreshes());
    }

    @Test
    void scansThe120PercentSlotsUnlessThe200PercentTaskWasAccepted() {
        assertTrue(shouldScan120Percent(true, false));
        assertFalse(shouldScan120Percent(true, true));
        assertFalse(shouldScan120Percent(false, false));
    }

    @Test
    void treatsA120PercentHitOnThe200PercentBadgeAsTheSameSlot() {
        PointData bonus200 = new PointData(85, 687);

        assertTrue(isSameSlot(bonus200, new PointData(86, 684)));
        assertFalse(isSameSlot(bonus200, new PointData(402, 685)));
    }
}
