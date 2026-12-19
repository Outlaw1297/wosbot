package dev.frostguard.engine.service;

import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.data.repository.TaskRunHistoryRepository;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/**
 * Bounded history of finished task runs for operator reporting (Telegram
 * {@code /recent} and {@code GET /api/v1/history}). The queue records every run
 * it executes; a run that returned normally but logged warnings stays
 * {@link TaskRunOutcome#COMPLETED} and carries the warning count, so an
 * unknown outcome is visible without being reported as a failure.
 */
public class TaskRunHistoryService {

    public static final Duration RETENTION = Duration.ofDays(7);
    public static final int DEFAULT_RECENT_LIMIT = 15;
    public static final int MAX_RECENT_LIMIT = 200;
    private static final int TELEGRAM_DETAIL_LENGTH = 140;
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);
    private static final DateTimeFormatter DAY_TIME = DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ROOT);

    private static volatile TaskRunHistoryService instance;

    private final TaskRunHistoryRepository repository;

    TaskRunHistoryService(TaskRunHistoryRepository repository) {
        this.repository = Objects.requireNonNull(repository);
    }

    public static TaskRunHistoryService obtain() {
        TaskRunHistoryService current = instance;
        if (current != null) {
            return current;
        }
        synchronized (TaskRunHistoryService.class) {
            if (instance == null) {
                instance = new TaskRunHistoryService(TaskRunHistoryRepository.getRepository());
            }
            return instance;
        }
    }

    public void record(TaskRunRecordData run) {
        repository.append(run, run.finishedAt().minus(RETENTION));
    }

    /** Newest runs first; {@code profileId} null means every profile. */
    public List<TaskRunRecordData> recent(Long profileId, int limit) {
        return repository.findRecent(profileId, clampLimit(limit));
    }

    /** Dashboard statistics for runs in {@code window} up to {@code now}; {@code profileId} null means every profile. */
    public TaskRunStatistics.Summary statistics(Long profileId, TaskRunStatistics.Window window, LocalDateTime now) {
        List<TaskRunRecordData> runs = repository.findFinishedSince(profileId, window.startFor(now));
        return TaskRunStatistics.summarize(runs, window, now);
    }

    public static int clampLimit(int limit) {
        if (limit <= 0) {
            return DEFAULT_RECENT_LIMIT;
        }
        return Math.min(limit, MAX_RECENT_LIMIT);
    }

    /**
     * Plain-text summary for Telegram, newest first; times are the bot PC's local
     * time. Older runs that do not fit in {@code maxChars} are counted, not cut mid-line.
     */
    public static String formatRecent(List<TaskRunRecordData> runs, LocalDateTime now, int maxChars) {
        StringBuilder text = new StringBuilder("🕘 Recent task runs (bot PC time)\n");
        if (runs == null || runs.isEmpty()) {
            return text.append("\nNo task runs recorded in the last ")
                    .append(RETENTION.toDays()).append(" days.").toString();
        }
        for (int i = 0; i < runs.size(); i++) {
            String block = formatRun(runs.get(i), now);
            String omitted = "\n… " + (runs.size() - i) + " older runs not shown";
            if (i > 0 && text.length() + block.length() + omitted.length() > maxChars) {
                return text.append(omitted).toString();
            }
            text.append(block);
        }
        return text.toString();
    }

    private static String formatRun(TaskRunRecordData run, LocalDateTime now) {
        StringBuilder block = new StringBuilder()
                .append('\n').append(formatTime(run.finishedAt(), now))
                .append(' ').append(outcomeMark(run))
                .append(' ').append(run.profileName())
                .append(" · ").append(run.taskName())
                .append(" · ").append(formatDuration(run));
        String summary = summary(run);
        if (!summary.isEmpty()) {
            block.append("\n    ").append(summary);
        }
        return block.append("\n    ").append(nextRun(run, now)).toString();
    }

    private static String outcomeMark(TaskRunRecordData run) {
        return switch (run.outcome()) {
            case COMPLETED -> run.warningCount() > 0 ? "⚠️" : "✅";
            case PREEMPTED -> "⏸️";
            case COOLDOWN -> "🧊";
            case FAILED -> "❌";
        };
    }

    private static String summary(TaskRunRecordData run) {
        String label = switch (run.outcome()) {
            case COMPLETED -> "";
            case PREEMPTED -> "preempted";
            case COOLDOWN -> "profile cooldown";
            case FAILED -> "failed";
        };
        String warnings = run.warningCount() == 0 ? ""
                : run.warningCount() + (run.warningCount() == 1 ? " warning" : " warnings");
        String head = label.isEmpty() ? warnings
                : warnings.isEmpty() ? label : label + ", " + warnings;
        String detail = shorten(run.detail());
        if (detail.isEmpty()) {
            return head;
        }
        return head.isEmpty() ? detail : head + ": " + detail;
    }

    private static String nextRun(TaskRunRecordData run, LocalDateTime now) {
        return run.nextRunAt() == null ? "→ removed from queue" : "→ next " + formatTime(run.nextRunAt(), now);
    }

    private static String formatTime(LocalDateTime time, LocalDateTime now) {
        return time.toLocalDate().equals(now.toLocalDate()) ? time.format(TIME) : time.format(DAY_TIME);
    }

    private static String formatDuration(TaskRunRecordData run) {
        long seconds = Math.max(0, Duration.between(run.startedAt(), run.finishedAt()).toSeconds());
        return seconds < 60 ? seconds + "s" : (seconds / 60) + "m " + (seconds % 60) + "s";
    }

    private static String shorten(String detail) {
        if (detail == null || detail.isBlank()) {
            return "";
        }
        String oneLine = detail.strip().replaceAll("\\s+", " ");
        return oneLine.length() <= TELEGRAM_DETAIL_LENGTH
                ? oneLine
                : oneLine.substring(0, TELEGRAM_DETAIL_LENGTH - 1) + "…";
    }
}
