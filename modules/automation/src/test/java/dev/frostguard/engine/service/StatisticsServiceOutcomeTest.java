package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.JobExecutionOutcome;
import dev.frostguard.api.domain.JobMetrics;

class StatisticsServiceOutcomeTest {

    @Test
    void applyOutcomeIncrementsSuccessOrFailureOnly() {
        JobMetrics metrics = new JobMetrics("Intel");
        StatisticsService.applyOutcome(metrics, JobExecutionOutcome.SUCCESS);
        StatisticsService.applyOutcome(metrics, JobExecutionOutcome.SUCCESS);
        StatisticsService.applyOutcome(metrics, JobExecutionOutcome.FAILURE);
        StatisticsService.applyOutcome(metrics, JobExecutionOutcome.NEUTRAL);
        StatisticsService.applyOutcome(metrics, null);

        assertEquals(2, metrics.getSuccessCount());
        assertEquals(1, metrics.getFailureCount());
        assertEquals(0, metrics.getNumberOfRuns());
    }
}
