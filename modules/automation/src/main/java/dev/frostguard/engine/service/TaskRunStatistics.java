package dev.frostguard.engine.service;

import dev.frostguard.api.domain.TaskRunRecordData;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/**
 * Aggregates recorded task runs for the local run dashboard. A completed run
 * that logged warnings is counted as {@link Category#WARNED}, never as clean,
 * so the clean rate does not hide routines that returned with an unknown outcome.
 */
public final class TaskRunStatistics {

    static final int MAX_ISSUES = 12;

    public enum Category {
        CLEAN, WARNED, PREEMPTED, COOLDOWN, FAILED;

        public static Category of(TaskRunRecordData run) {
            return switch (run.outcome()) {
                case COMPLETED -> run.warningCount() > 0 ? WARNED : CLEAN;
                case PREEMPTED -> PREEMPTED;
                case COOLDOWN -> COOLDOWN;
                case FAILED -> FAILED;
            };
        }
    }

    /** Dashboard time ranges; buckets are aligned to the bot PC's local clock. */
    public enum Window {
        DAY("24h", Duration.ofHours(1), 24),
        THREE_DAYS("3d", Duration.ofHours(6), 12),
        WEEK("7d", Duration.ofDays(1), 7);

        private final String key;
        private final Duration bucket;
        private final int buckets;

        Window(String key, Duration bucket, int buckets) {
            this.key = key;
            this.bucket = bucket;
            this.buckets = buckets;
        }

        public String key() {
            return key;
        }

        public Duration bucket() {
            return bucket;
        }

        public int buckets() {
            return buckets;
        }

        public static Optional<Window> fromKey(String key) {
            if (key == null || key.isBlank()) {
                return Optional.of(DAY);
            }
            String normalized = key.trim().toLowerCase(Locale.ROOT);
            for (Window window : values()) {
                if (window.key.equals(normalized)) {
                    return Optional.of(window);
                }
            }
            return Optional.empty();
        }

        /** Start of the oldest bucket, so the newest bucket contains {@code now}. */
        public LocalDateTime startFor(LocalDateTime now) {
            return currentBucketStart(now).minus(bucket.multipliedBy(buckets - 1L));
        }

        private LocalDateTime currentBucketStart(LocalDateTime now) {
            if (bucket.equals(Duration.ofDays(1))) {
                return now.toLocalDate().atStartOfDay();
            }
            LocalDateTime hour = now.truncatedTo(ChronoUnit.HOURS);
            int hoursPerBucket = (int) bucket.toHours();
            return hour.withHour(hour.getHour() - hour.getHour() % hoursPerBucket);
        }
    }

    public record Tally(int runs, int clean, int warned, int preempted, int cooldown, int failed,
                        long busySeconds, long maxSeconds, LocalDateTime lastFinishedAt) {

        public long averageSeconds() {
            return runs == 0 ? 0 : Math.round((double) busySeconds / runs);
        }

        public int count(Category category) {
            return switch (category) {
                case CLEAN -> clean;
                case WARNED -> warned;
                case PREEMPTED -> preempted;
                case COOLDOWN -> cooldown;
                case FAILED -> failed;
            };
        }
    }

    public record Bucket(LocalDateTime start, Tally tally) {
    }

    public record TaskRow(String taskName, Tally tally) {
    }

    public record AccountRow(long accountId, String accountName, Tally tally) {
    }

    /** Non-clean runs grouped by task, category and message; {@code detail} is the latest wording. */
    public record Issue(String taskName, Category category, String detail, int count, LocalDateTime lastSeenAt) {
    }

    public record Summary(Window window, LocalDateTime from, LocalDateTime to, Tally totals,
                          List<Bucket> timeline, List<TaskRow> tasks, List<AccountRow> accounts,
                          List<Issue> issues) {
    }

    private TaskRunStatistics() {
    }

    /** Summarizes runs that finished between the window start and {@code now}. */
    public static Summary summarize(List<TaskRunRecordData> runs, Window window, LocalDateTime now) {
        LocalDateTime from = window.startFor(now);
        Accumulator totals = new Accumulator();
        List<Accumulator> buckets = new ArrayList<>();
        for (int i = 0; i < window.buckets(); i++) {
            buckets.add(new Accumulator());
        }
        Map<String, Accumulator> tasks = new LinkedHashMap<>();
        Map<Long, Accumulator> accounts = new LinkedHashMap<>();
        Map<Long, String> accountNames = new LinkedHashMap<>();
        Map<String, IssueAccumulator> issues = new LinkedHashMap<>();

        for (TaskRunRecordData run : runs) {
            if (run.finishedAt().isBefore(from) || run.finishedAt().isAfter(now)) {
                continue;
            }
            totals.add(run);
            buckets.get(bucketIndex(window, from, run.finishedAt())).add(run);
            tasks.computeIfAbsent(run.taskName(), name -> new Accumulator()).add(run);
            accounts.computeIfAbsent(run.profileId(), id -> new Accumulator()).add(run);
            accountNames.merge(run.profileId(), run.profileName(),
                    (kept, candidate) -> latestName(accounts.get(run.profileId()), run, kept, candidate));
            Category category = Category.of(run);
            if (category != Category.CLEAN) {
                String detail = run.detail() == null ? "" : run.detail().strip();
                String key = run.taskName() + '\u0000' + category + '\u0000' + issueKey(detail);
                issues.computeIfAbsent(key, ignored -> new IssueAccumulator(run.taskName(), category))
                        .add(detail, run.finishedAt());
            }
        }

        List<Bucket> timeline = new ArrayList<>();
        for (int i = 0; i < buckets.size(); i++) {
            timeline.add(new Bucket(from.plus(window.bucket().multipliedBy(i)), buckets.get(i).toTally()));
        }
        List<TaskRow> taskRows = tasks.entrySet().stream()
                .map(entry -> new TaskRow(entry.getKey(), entry.getValue().toTally()))
                .sorted(Comparator.comparingInt((TaskRow row) -> row.tally().runs()).reversed()
                        .thenComparing(TaskRow::taskName))
                .toList();
        List<AccountRow> accountRows = accounts.entrySet().stream()
                .map(entry -> new AccountRow(entry.getKey(), accountNames.get(entry.getKey()),
                        entry.getValue().toTally()))
                .sorted(Comparator.comparing(AccountRow::accountName, String.CASE_INSENSITIVE_ORDER))
                .toList();
        List<Issue> issueRows = issues.values().stream()
                .map(IssueAccumulator::toIssue)
                .sorted(Comparator.comparingInt(Issue::count).reversed()
                        .thenComparing(Issue::lastSeenAt, Comparator.reverseOrder()))
                .limit(MAX_ISSUES)
                .toList();
        return new Summary(window, from, now, totals.toTally(), timeline, taskRows, accountRows, issueRows);
    }

    private static int bucketIndex(Window window, LocalDateTime from, LocalDateTime finishedAt) {
        long index = Duration.between(from, finishedAt).toMillis() / window.bucket().toMillis();
        return (int) Math.min(index, window.buckets() - 1L);
    }

    /** Counters, timers and coordinates vary between otherwise identical messages. */
    static String issueKey(String detail) {
        return detail.toLowerCase(Locale.ROOT).replaceAll("\\d+", "#").replaceAll("\\s+", " ");
    }

    private static String latestName(Accumulator account, TaskRunRecordData run, String kept, String candidate) {
        return run.finishedAt().equals(account.lastFinishedAt) ? candidate : kept;
    }

    private static long durationSeconds(TaskRunRecordData run) {
        return Math.max(0, Duration.between(run.startedAt(), run.finishedAt()).toSeconds());
    }

    private static final class Accumulator {
        private int runs;
        private final int[] byCategory = new int[Category.values().length];
        private long busySeconds;
        private long maxSeconds;
        private LocalDateTime lastFinishedAt;

        void add(TaskRunRecordData run) {
            runs++;
            byCategory[Category.of(run).ordinal()]++;
            long seconds = durationSeconds(run);
            busySeconds += seconds;
            maxSeconds = Math.max(maxSeconds, seconds);
            if (lastFinishedAt == null || run.finishedAt().isAfter(lastFinishedAt)) {
                lastFinishedAt = run.finishedAt();
            }
        }

        Tally toTally() {
            return new Tally(runs,
                    byCategory[Category.CLEAN.ordinal()],
                    byCategory[Category.WARNED.ordinal()],
                    byCategory[Category.PREEMPTED.ordinal()],
                    byCategory[Category.COOLDOWN.ordinal()],
                    byCategory[Category.FAILED.ordinal()],
                    busySeconds, maxSeconds, lastFinishedAt);
        }
    }

    private static final class IssueAccumulator {
        private final String taskName;
        private final Category category;
        private String detail = "";
        private int count;
        private LocalDateTime lastSeenAt;

        IssueAccumulator(String taskName, Category category) {
            this.taskName = taskName;
            this.category = category;
        }

        void add(String runDetail, LocalDateTime finishedAt) {
            count++;
            if (lastSeenAt == null || finishedAt.isAfter(lastSeenAt)) {
                lastSeenAt = finishedAt;
                detail = runDetail;
            }
        }

        Issue toIssue() {
            return new Issue(taskName, category, detail, count, lastSeenAt);
        }
    }
}
