package dev.frostguard.app.panel.misc;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.JobMetrics;
import dev.frostguard.api.domain.ProfilesData;

class OverallStatisticsAggregatorTest {

    @Test
    void ranksAccountsByTotalTimeThenRuns() {
        ProfilesData heavy = profile(
                task("Intel", 2, 2, 0, 60_000),
                Map.of("Intel Beast", 3));
        ProfilesData busy = profile(
                task("Gather", 10, 9, 1, 40_000),
                Map.of("Gather Marches Deployed", 10));
        ProfilesData light = profile(
                task("Mail", 1, 1, 0, 5_000),
                Map.of());

        OverallStatisticsAggregator.OverallSnapshot snapshot = OverallStatisticsAggregator.aggregate(List.of(
                new OverallStatisticsAggregator.ProfileMetricsSource("Heavy", heavy),
                new OverallStatisticsAggregator.ProfileMetricsSource("Busy", busy),
                new OverallStatisticsAggregator.ProfileMetricsSource("Light", light)));

        assertEquals(List.of("Heavy", "Busy", "Light"),
                snapshot.accountsByTime().stream().map(OverallStatisticsAggregator.AccountRankingRow::accountName).toList());
        assertEquals(13, snapshot.summary().totalRuns());
        assertEquals(12, snapshot.summary().totalSuccesses());
        assertEquals(1, snapshot.summary().totalFailures());
        assertEquals(13, snapshot.summary().totalActions());
    }

    @Test
    void mergesTaskRowsAcrossProfilesAndKeepsLatestTimestamp() {
        ProfilesData a = profile(
                task("Intel", 2, 2, 0, 10_000, "2026-12-11 09:00:00", 2, 1),
                Map.of());
        ProfilesData b = profile(
                task("Intel", 3, 1, 2, 20_000, "2026-12-11 11:00:00", 4, 3),
                Map.of());

        OverallStatisticsAggregator.OverallSnapshot snapshot = OverallStatisticsAggregator.aggregate(List.of(
                new OverallStatisticsAggregator.ProfileMetricsSource("A", a),
                new OverallStatisticsAggregator.ProfileMetricsSource("B", b)));

        assertEquals(1, snapshot.tasks().size());
        OverallStatisticsAggregator.AggregatedTaskRow intel = snapshot.tasks().get(0);
        assertEquals("Intel", intel.taskName());
        assertEquals(5, intel.runs());
        assertEquals(3, intel.successes());
        assertEquals(2, intel.failures());
        assertEquals(30_000, intel.totalTimeMs());
        assertEquals(6, intel.totalOcrFailures());
        assertEquals(4, intel.totalImgFailures());
        assertEquals("2026-12-11 11:00:00", intel.lastRun());
    }

    @Test
    void groupsAndSumsCountersByCategory() {
        Map<String, Integer> counters = Map.of(
                "Arena Battles Won", 2,
                "Intel Beast", 5,
                "Custom Mystery", 1);
        Map<String, Map<String, Integer>> grouped = OverallStatisticsAggregator.groupCounters(counters);
        assertEquals(2, grouped.get("Combat").get("Arena Battles Won"));
        assertEquals(5, grouped.get("Intel & Exploration").get("Intel Beast"));
        assertEquals(1, grouped.get("Other").get("Custom Mystery"));
        assertTrue(grouped.get("Economy").isEmpty());
    }

    @Test
    void laterTimestampPrefersNewerNonBlankValue() {
        assertEquals("2026-12-11 12:00:00",
                OverallStatisticsAggregator.laterTimestamp("2026-12-11 10:00:00", "2026-12-11 12:00:00"));
        assertEquals("2026-12-11 10:00:00",
                OverallStatisticsAggregator.laterTimestamp("2026-12-11 10:00:00", ""));
        assertEquals("2026-12-11 10:00:00",
                OverallStatisticsAggregator.laterTimestamp(null, "2026-12-11 10:00:00"));
    }

    private static ProfilesData profile(JobMetrics task, Map<String, Integer> counters) {
        ProfilesData data = new ProfilesData();
        data.getTaskStatistics().put(task.getTaskName(), task);
        data.getCustomCounters().putAll(counters);
        return data;
    }

    private static JobMetrics task(String name, int runs, int success, int failed, long timeMs) {
        return task(name, runs, success, failed, timeMs, "2026-12-11 08:00:00", 0, 0);
    }

    private static JobMetrics task(
            String name, int runs, int success, int failed, long timeMs,
            String lastRun, int ocr, int img) {
        JobMetrics metrics = new JobMetrics(name);
        metrics.setNumberOfRuns(runs);
        metrics.setSuccessCount(success);
        metrics.setFailureCount(failed);
        metrics.setTotalExecutionTimeMs(timeMs);
        metrics.setLastRunTime(lastRun);
        metrics.setTotalOcrFailures(ocr);
        metrics.setTotalTemplateSearchFailures(img);
        return metrics;
    }
}
