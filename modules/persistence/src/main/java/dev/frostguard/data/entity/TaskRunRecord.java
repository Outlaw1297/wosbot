package dev.frostguard.data.entity;

import java.time.LocalDateTime;
import java.util.UUID;

import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import jakarta.persistence.Access;
import jakarta.persistence.AccessType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;

/** One finished task run, kept for a bounded retention window. */
@Entity
@Table(name = "task_run_history", indexes = {
        @Index(name = "ix_task_run_history_finished_at", columnList = "finished_at"),
        @Index(name = "ix_task_run_history_profile_finished_at", columnList = "profile_id, finished_at")})
@Access(AccessType.FIELD)
public class TaskRunRecord {

    public static final int MAX_NAME_LENGTH = 255;
    public static final int MAX_DETAIL_LENGTH = 500;

    // A UUID key, like the other recent tables: Hibernate's SQLite identity DDL
    // drops the column type when smaller columns sort first, leaving ids null.
    @Id
    @Column(name = "id", nullable = false, unique = true, length = 36)
    private String id;

    @Column(name = "profile_id", nullable = false)
    private long profileId;

    @Column(name = "profile_name", nullable = false, length = MAX_NAME_LENGTH)
    private String profileName;

    @Column(name = "task_name", nullable = false, length = MAX_NAME_LENGTH)
    private String taskName;

    @Column(name = "started_at", nullable = false)
    private LocalDateTime startedAt;

    @Column(name = "finished_at", nullable = false)
    private LocalDateTime finishedAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "outcome", nullable = false, length = 32)
    private TaskRunOutcome outcome;

    @Column(name = "warning_count", nullable = false)
    private int warningCount;

    @Column(name = "detail", length = MAX_DETAIL_LENGTH)
    private String detail;

    @Column(name = "next_run_at")
    private LocalDateTime nextRunAt;

    protected TaskRunRecord() {}

    public static TaskRunRecord from(TaskRunRecordData data) {
        TaskRunRecord record = new TaskRunRecord();
        record.id = UUID.randomUUID().toString();
        record.profileId = data.profileId();
        record.profileName = truncate(data.profileName(), MAX_NAME_LENGTH, "");
        record.taskName = truncate(data.taskName(), MAX_NAME_LENGTH, "");
        record.startedAt = data.startedAt();
        record.finishedAt = data.finishedAt();
        record.outcome = data.outcome();
        record.warningCount = Math.max(0, data.warningCount());
        record.detail = truncate(data.detail(), MAX_DETAIL_LENGTH, null);
        record.nextRunAt = data.nextRunAt();
        return record;
    }

    public TaskRunRecordData toData() {
        return new TaskRunRecordData(profileId, profileName, taskName, startedAt, finishedAt,
                outcome, warningCount, detail, nextRunAt);
    }

    private static String truncate(String value, int maxLength, String blankValue) {
        if (value == null || value.isBlank()) {
            return blankValue;
        }
        String trimmed = value.strip();
        return trimmed.length() <= maxLength ? trimmed : trimmed.substring(0, maxLength - 1) + "…";
    }
}
