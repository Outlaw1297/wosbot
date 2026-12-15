package dev.frostguard.tasks.city;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;

class TrainingRoutineSchedulingTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 7, 27, 4, 26, 31);

    @Test
    void upgradingQueueWakesAtEarlierTrainingCompletion() {
        LocalDateTime trainingCompletion = NOW.plusMinutes(4);
        LocalDateTime cityBuildRun = NOW.plusMinutes(7);

        LocalDateTime wakeup = TrainingRoutine.selectUpgradingWakeup(
                NOW, List.of(trainingCompletion), cityBuildRun, null);

        assertEquals(trainingCompletion, wakeup);
    }

    @Test
    void upgradingQueueWakesAtEarlierCityBuildRun() {
        LocalDateTime trainingCompletion = NOW.plusMinutes(8);
        LocalDateTime cityBuildRun = NOW.plusMinutes(3);

        LocalDateTime wakeup = TrainingRoutine.selectUpgradingWakeup(
                NOW, List.of(trainingCompletion), cityBuildRun, null);

        assertEquals(cityBuildRun, wakeup);
    }

    @Test
    void constructionHandoffCanWakeTrainingBeforeOtherEvents() {
        LocalDateTime constructionCheck = NOW.plusMinutes(2);

        LocalDateTime wakeup = TrainingRoutine.selectUpgradingWakeup(
                NOW, List.of(NOW.plusMinutes(6)), NOW.plusMinutes(5), constructionCheck);

        assertEquals(constructionCheck, wakeup);
    }

    @Test
    void tenMinuteFallbackIsUsedWhenNoFutureEventIsKnown() {
        LocalDateTime wakeup = TrainingRoutine.selectUpgradingWakeup(
                NOW, List.of(NOW.minusMinutes(1)), null, NOW);

        assertEquals(NOW.plusMinutes(10), wakeup);
    }

    @Test
    void knownEventAfterTenMinutesAvoidsPeriodicPolling() {
        LocalDateTime trainingCompletion = NOW.plusMinutes(45);

        LocalDateTime wakeup = TrainingRoutine.selectUpgradingWakeup(
                NOW, List.of(trainingCompletion), null, null);

        assertEquals(trainingCompletion, wakeup);
    }

    @Test
    void unresolvedRowPullsALaterPlanForwardToTheShortRetry() {
        LocalDateTime laterCompletion = NOW.plusHours(3);

        LocalDateTime next = TrainingRoutine.capForUnresolvedRow(laterCompletion, NOW, true);

        assertEquals(NOW.plusMinutes(5), next);
    }

    @Test
    void unresolvedRowKeepsAnEarlierPlan() {
        LocalDateTime soonCompletion = NOW.plusMinutes(2);

        assertEquals(soonCompletion, TrainingRoutine.capForUnresolvedRow(soonCompletion, NOW, true));
    }

    @Test
    void unresolvedRowWithoutAPlanStillRetriesSoon() {
        assertEquals(NOW.plusMinutes(5), TrainingRoutine.capForUnresolvedRow(null, NOW, true));
    }

    @Test
    void resolvedQueuesKeepThePlannedRun() {
        LocalDateTime laterCompletion = NOW.plusHours(3);

        assertEquals(laterCompletion, TrainingRoutine.capForUnresolvedRow(laterCompletion, NOW, false));
        assertNull(TrainingRoutine.capForUnresolvedRow(null, NOW, false));
    }
}
