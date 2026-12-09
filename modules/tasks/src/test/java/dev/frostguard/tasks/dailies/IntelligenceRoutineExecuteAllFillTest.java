package dev.frostguard.tasks.dailies;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class IntelligenceRoutineExecuteAllFillTest {

    @Test
    void fullBlueFillStaysActive() {
        assertEquals(IntelligenceRoutine.ExecuteAllState.ACTIVE,
                IntelligenceRoutine.classifyExecuteAllFill(18_974, 4));
    }

    @Test
    void partialOrEmptyFillStaysUnknown() {
        assertEquals(IntelligenceRoutine.ExecuteAllState.UNKNOWN,
                IntelligenceRoutine.classifyExecuteAllFill(1_364, 248));
        assertEquals(IntelligenceRoutine.ExecuteAllState.UNKNOWN,
                IntelligenceRoutine.classifyExecuteAllFill(2_393, 248));
        assertEquals(IntelligenceRoutine.ExecuteAllState.UNKNOWN,
                IntelligenceRoutine.classifyExecuteAllFill(0, 248));
    }

    @Test
    void fullGreyFillWithNoBlueIsExhausted() {
        assertEquals(IntelligenceRoutine.ExecuteAllState.EXHAUSTED,
                IntelligenceRoutine.classifyExecuteAllFill(4, 18_000));
        assertEquals(IntelligenceRoutine.ExecuteAllState.EXHAUSTED,
                IntelligenceRoutine.classifyExecuteAllFill(0, 22_618));
    }

    @Test
    void markersStayAvailableWhenExecuteAllIsNotBlue() {
        assertEquals(IntelligenceRoutine.IntelDispatch.EXECUTE_ALL,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.ACTIVE, true, false));
        assertEquals(IntelligenceRoutine.IntelDispatch.MANUAL,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.UNKNOWN, true, false));
        assertEquals(IntelligenceRoutine.IntelDispatch.MANUAL,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.EXHAUSTED, true, false));
        assertEquals(IntelligenceRoutine.IntelDispatch.MANUAL,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.ABSENT, true, false));
        assertEquals(IntelligenceRoutine.IntelDispatch.FINISHED,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.EXHAUSTED, false, false));
        assertEquals(IntelligenceRoutine.IntelDispatch.REREAD,
                IntelligenceRoutine.chooseIntelDispatch(IntelligenceRoutine.ExecuteAllState.UNKNOWN, false, false));
    }

    @Test
    void greenClaimAllBeatsManualMarkersWhenExecuteAllIsNotBlue() {
        assertEquals(IntelligenceRoutine.IntelDispatch.CLAIM,
                IntelligenceRoutine.chooseIntelDispatch(
                        IntelligenceRoutine.ExecuteAllState.EXHAUSTED, true, true));
        assertEquals(IntelligenceRoutine.IntelDispatch.EXECUTE_ALL,
                IntelligenceRoutine.chooseIntelDispatch(
                        IntelligenceRoutine.ExecuteAllState.ACTIVE, true, true));
    }
}
