package dev.frostguard.api.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

class JobMetricsOutcomeTest {

    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void legacyJsonWithoutOutcomeFieldsDefaultsToZero() throws Exception {
        String legacy = "{\"routineName\":\"Intel\",\"executionCount\":4,\"cumulativeTimeMs\":12000,"
                + "\"lastExecutedAt\":\"2026-12-11 10:00:00\",\"ocrErrorCount\":2,\"matchErrorCount\":1}";
        JobMetrics metrics = mapper.readValue(legacy, JobMetrics.class);
        assertEquals("Intel", metrics.getTaskName());
        assertEquals(4, metrics.getNumberOfRuns());
        assertEquals(0, metrics.getSuccessCount());
        assertEquals(0, metrics.getFailureCount());
    }

    @Test
    void roundTripsSuccessAndFailureCounts() throws Exception {
        JobMetrics metrics = new JobMetrics("Heal Troops");
        metrics.setNumberOfRuns(5);
        metrics.setSuccessCount(4);
        metrics.setFailureCount(1);
        String json = mapper.writeValueAsString(metrics);
        JobMetrics restored = mapper.readValue(json, JobMetrics.class);
        assertEquals(4, restored.getSuccessCount());
        assertEquals(1, restored.getFailureCount());
        assertEquals(5, restored.getNumberOfRuns());
    }
}
