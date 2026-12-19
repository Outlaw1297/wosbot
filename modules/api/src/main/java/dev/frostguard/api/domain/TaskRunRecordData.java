package dev.frostguard.api.domain;

import java.time.LocalDateTime;

/**
 * One finished task run as the queue recorded it.
 *
 * @param warningCount warnings and errors the task logged during the run
 * @param detail       failure or preemption reason, otherwise the first logged warning; may be null
 * @param nextRunAt    next scheduled run, or null when the task left the queue
 */
public record TaskRunRecordData(
        long profileId,
        String profileName,
        String taskName,
        LocalDateTime startedAt,
        LocalDateTime finishedAt,
        TaskRunOutcome outcome,
        int warningCount,
        String detail,
        LocalDateTime nextRunAt) {
}
