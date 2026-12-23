package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.frostguard.api.domain.MarchActivityType;
import dev.frostguard.api.domain.MarchCountdownKind;
import dev.frostguard.api.domain.MarchMovementPhase;
import dev.frostguard.api.domain.MarchSlotAvailability;
import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.api.domain.MarchSlotStatus;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class PolarRallyTrackerTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 23, 12, 53, 43);

    private final PolarRallyTracker tracker = new PolarRallyTracker();

    @Test
    void ralliesThatFilledEarlyStopCountingOnceTheirMarchesAreIdle() {
        // Observed live: three predictions pending while five of six marches were already idle.
        launch(8, 40, 69);

        int out = tracker.reconcile(List.of(stationed(1), idle(2), idle(3), idle(4), idle(5), idle(6)), NOW);

        assertEquals(1, out);
        assertEquals(NOW.plusSeconds(69), tracker.earliestReturn(NOW), "the latest launch is the one still out");
    }

    @Test
    void allMarchesIdleClearsEveryPrediction() {
        launch(60, 120);

        assertEquals(0, tracker.reconcile(List.of(idle(1), idle(2)), NOW));
        assertNull(tracker.earliestReturn(NOW));
    }

    @Test
    void ralliesStillGatheringMarchingOrReturningKeepCounting() {
        launch(60, 120, 180);

        assertEquals(3, tracker.reconcile(
                List.of(rallyGathering(1), marching(2), returning(3), idle(4), idle(5), idle(6)), NOW));
    }

    @Test
    void gatheringAndParkedTroopsDoNotStandInForRallies() {
        launch(60, 120);

        assertEquals(0, tracker.reconcile(List.of(
                busy(1, MarchActivityType.GATHER, MarchMovementPhase.WORKING),
                busy(2, MarchActivityType.REINFORCEMENT, MarchMovementPhase.STATIONED),
                busy(3, MarchActivityType.ENCAMPMENT, MarchMovementPhase.STATIONED),
                busy(4, MarchActivityType.GARRISONED, MarchMovementPhase.STATIONED),
                idle(5), locked(6)), NOW));
    }

    @Test
    void unreadableQueueOrRowsLeaveThePredictionsAlone() {
        launch(60, 120);

        assertEquals(2, tracker.reconcile(List.of(), NOW));
        assertEquals(2, tracker.reconcile(List.of(unreadable(1), unreadable(2), idle(3)), NOW));
        assertEquals(NOW.plusSeconds(60), tracker.earliestReturn(NOW));
    }

    @Test
    void otherOccupiedMarchesNeverRaiseTheCount() {
        launch(60);

        assertEquals(1, tracker.reconcile(List.of(marching(1), marching(2), marching(3)), NOW));
    }

    @Test
    void elapsedPredictionsAreDropped() {
        launch(-1, 60);

        assertEquals(1, tracker.activeCount(NOW));
    }

    @Test
    void loneProfileRechecksWithinFortyFiveSecondsWhileRalliesAreOut() {
        launch(150);

        assertEquals(NOW.plusSeconds(45), tracker.nextCheckAt(NOW.plusSeconds(150), true, NOW));
        assertEquals(NOW.plusSeconds(20), tracker.nextCheckAt(NOW.plusSeconds(20), true, NOW));
    }

    @Test
    void sharedBotKeepsThePlannedTime() {
        launch(150);

        assertEquals(NOW.plusSeconds(150), tracker.nextCheckAt(NOW.plusSeconds(150), false, NOW));
    }

    @Test
    void noTrackedRallyKeepsThePlannedTime() {
        assertEquals(NOW.plusHours(1), tracker.nextCheckAt(NOW.plusHours(1), true, NOW));
    }

    private void launch(int... returnsInSeconds) {
        for (int seconds : returnsInSeconds) {
            tracker.recordLaunch(NOW.plusSeconds(seconds));
        }
    }

    private static MarchSlotState idle(int slot) {
        return MarchSlotState.of(slot, MarchSlotStatus.IDLE);
    }

    private static MarchSlotState locked(int slot) {
        return MarchSlotState.of(slot, MarchSlotStatus.LOCKED);
    }

    private static MarchSlotState stationed(int slot) {
        return busy(slot, MarchActivityType.UNKNOWN, MarchMovementPhase.STATIONED);
    }

    private static MarchSlotState rallyGathering(int slot) {
        return busy(slot, MarchActivityType.RALLY, MarchMovementPhase.PREPARING);
    }

    private static MarchSlotState marching(int slot) {
        return busy(slot, MarchActivityType.UNKNOWN, MarchMovementPhase.UNKNOWN);
    }

    private static MarchSlotState returning(int slot) {
        return busy(slot, MarchActivityType.UNKNOWN, MarchMovementPhase.RETURNING);
    }

    private static MarchSlotState busy(int slot, MarchActivityType activity, MarchMovementPhase phase) {
        return new MarchSlotState(slot, MarchSlotStatus.BUSY_UNKNOWN, MarchSlotAvailability.OCCUPIED, activity,
                phase, null, Duration.ofSeconds(30), MarchCountdownKind.UNKNOWN, null);
    }

    private static MarchSlotState unreadable(int slot) {
        return new MarchSlotState(slot, MarchSlotStatus.BUSY_UNKNOWN, MarchSlotAvailability.UNKNOWN,
                MarchActivityType.UNKNOWN, MarchMovementPhase.UNKNOWN, null, null, MarchCountdownKind.NONE, null);
    }
}
