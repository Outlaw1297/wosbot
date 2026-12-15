package dev.frostguard.app.panel.misc;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import dev.frostguard.api.domain.JobMetrics;
import dev.frostguard.api.domain.ProfilesData;

/**
 * Pure aggregation of per-profile {@link ProfilesData} into workspace-wide overall stats rows.
 */
public final class OverallStatisticsAggregator {

    public record ProfileMetricsSource(String accountName, ProfilesData stats) {
        public ProfileMetricsSource {
            Objects.requireNonNull(accountName, "accountName");
            stats = stats == null ? new ProfilesData() : stats;
        }
    }

    public record AccountRankingRow(
            String accountName,
            int runs,
            int successes,
            int failures,
            long totalTimeMs,
            int actions) {
    }

    public record AggregatedTaskRow(
            String taskName,
            int runs,
            int successes,
            int failures,
            long totalTimeMs,
            long totalOcrFailures,
            long totalImgFailures,
            String lastRun) {
        public long averageTimeMs() {
            return runs > 0 ? totalTimeMs / runs : 0L;
        }

        public double averageOcrFailures() {
            return runs > 0 ? (double) totalOcrFailures / runs : 0.0;
        }

        public double averageImgFailures() {
            return runs > 0 ? (double) totalImgFailures / runs : 0.0;
        }
    }

    public record SummaryTotals(
            int totalRuns,
            int totalSuccesses,
            int totalFailures,
            long totalTimeMs,
            long totalOcrFailures,
            long totalImgFailures,
            int totalActions) {
        public double averageOcrFailures() {
            return totalRuns > 0 ? (double) totalOcrFailures / totalRuns : 0.0;
        }

        public double averageImgFailures() {
            return totalRuns > 0 ? (double) totalImgFailures / totalRuns : 0.0;
        }
    }

    public record OverallSnapshot(
            SummaryTotals summary,
            List<AccountRankingRow> accountsByTime,
            List<AggregatedTaskRow> tasks,
            Map<String, Integer> counters) {
    }

    private OverallStatisticsAggregator() {
    }

    public static OverallSnapshot aggregate(List<ProfileMetricsSource> sources) {
        List<ProfileMetricsSource> input = sources == null ? List.of() : sources;
        Map<String, AggregatedTaskRow> tasks = new HashMap<>();
        Map<String, Integer> counters = new LinkedHashMap<>();
        List<AccountRankingRow> accounts = new ArrayList<>();

        int totalRuns = 0;
        int totalSuccesses = 0;
        int totalFailures = 0;
        long totalTimeMs = 0L;
        long totalOcr = 0L;
        long totalImg = 0L;
        int totalActions = 0;

        for (ProfileMetricsSource source : input) {
            ProfilesData stats = source.stats();
            int accountRuns = 0;
            int accountSuccess = 0;
            int accountFailure = 0;
            long accountTime = 0L;
            int accountActions = 0;

            for (JobMetrics metrics : stats.getTaskStatistics().values()) {
                if (metrics == null || metrics.getTaskName() == null || metrics.getTaskName().isBlank()) {
                    continue;
                }
                accountRuns += metrics.getNumberOfRuns();
                accountSuccess += metrics.getSuccessCount();
                accountFailure += metrics.getFailureCount();
                accountTime += metrics.getTotalExecutionTimeMs();
                tasks.merge(metrics.getTaskName(), fromMetrics(metrics), OverallStatisticsAggregator::mergeTasks);
            }

            for (Map.Entry<String, Integer> entry : stats.getCustomCounters().entrySet()) {
                if (entry.getKey() == null || entry.getValue() == null) {
                    continue;
                }
                accountActions += entry.getValue();
                counters.merge(entry.getKey(), entry.getValue(), Integer::sum);
            }

            accounts.add(new AccountRankingRow(
                    source.accountName(),
                    accountRuns,
                    accountSuccess,
                    accountFailure,
                    accountTime,
                    accountActions));

            totalRuns += accountRuns;
            totalSuccesses += accountSuccess;
            totalFailures += accountFailure;
            totalTimeMs += accountTime;
            totalActions += accountActions;
        }

        for (AggregatedTaskRow row : tasks.values()) {
            totalOcr += row.totalOcrFailures();
            totalImg += row.totalImgFailures();
        }

        List<AccountRankingRow> ranked = accounts.stream()
                .sorted(Comparator
                        .comparingLong(AccountRankingRow::totalTimeMs).reversed()
                        .thenComparing(Comparator.comparingInt(AccountRankingRow::runs).reversed())
                        .thenComparing(AccountRankingRow::accountName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        List<AggregatedTaskRow> taskRows = tasks.values().stream()
                .sorted(Comparator
                        .comparingInt(AggregatedTaskRow::runs).reversed()
                        .thenComparing(AggregatedTaskRow::taskName, String.CASE_INSENSITIVE_ORDER))
                .toList();

        return new OverallSnapshot(
                new SummaryTotals(
                        totalRuns,
                        totalSuccesses,
                        totalFailures,
                        totalTimeMs,
                        totalOcr,
                        totalImg,
                        totalActions),
                ranked,
                taskRows,
                Map.copyOf(counters));
    }

    public static Map<String, Map<String, Integer>> groupCounters(Map<String, Integer> counters) {
        Map<String, Map<String, Integer>> grouped = new LinkedHashMap<>();
        for (String category : StatisticsDisplayCategories.CATEGORY_ORDER) {
            grouped.put(category, new LinkedHashMap<>());
        }
        if (counters == null) {
            return grouped;
        }
        for (Map.Entry<String, Integer> entry : counters.entrySet()) {
            String category = StatisticsDisplayCategories.categoryFor(entry.getKey());
            grouped.computeIfAbsent(category, ignored -> new LinkedHashMap<>())
                    .put(entry.getKey(), entry.getValue());
        }
        return grouped;
    }

    public static String formatDuration(long totalTimeMs) {
        double totalHours = totalTimeMs / 3_600_000.0;
        if (totalHours >= 1.0) {
            return String.format("%.1fh", totalHours);
        }
        return String.format("%.0fm", totalTimeMs / 60_000.0);
    }

    private static AggregatedTaskRow fromMetrics(JobMetrics metrics) {
        return new AggregatedTaskRow(
                metrics.getTaskName(),
                metrics.getNumberOfRuns(),
                metrics.getSuccessCount(),
                metrics.getFailureCount(),
                metrics.getTotalExecutionTimeMs(),
                metrics.getTotalOcrFailures(),
                metrics.getTotalTemplateSearchFailures(),
                blankToEmpty(metrics.getLastRunTime()));
    }

    private static AggregatedTaskRow mergeTasks(AggregatedTaskRow left, AggregatedTaskRow right) {
        return new AggregatedTaskRow(
                left.taskName(),
                left.runs() + right.runs(),
                left.successes() + right.successes(),
                left.failures() + right.failures(),
                left.totalTimeMs() + right.totalTimeMs(),
                left.totalOcrFailures() + right.totalOcrFailures(),
                left.totalImgFailures() + right.totalImgFailures(),
                laterTimestamp(left.lastRun(), right.lastRun()));
    }

    static String laterTimestamp(String left, String right) {
        String a = blankToEmpty(left);
        String b = blankToEmpty(right);
        if (a.isEmpty()) {
            return b;
        }
        if (b.isEmpty()) {
            return a;
        }
        return a.compareTo(b) >= 0 ? a : b;
    }

    private static String blankToEmpty(String value) {
        return value == null ? "" : value.trim();
    }
}
