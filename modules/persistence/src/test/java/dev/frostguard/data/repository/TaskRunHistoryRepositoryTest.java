package dev.frostguard.data.repository;

import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.data.access.DataStore;
import dev.frostguard.data.entity.TaskRunRecord;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskRunHistoryRepositoryTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2026, 12, 18, 19, 0);

    private Path database;
    private DataStore store;
    private TaskRunHistoryRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        database = Files.createTempFile("frostguard-task-run-history-", ".db");
        store = DataStore.openIsolated(Map.of(
                "jakarta.persistence.jdbc.url", "jdbc:sqlite:" + database,
                "hibernate.hbm2ddl.auto", "create-drop"));
        repository = new TaskRunHistoryRepository(store);
    }

    @AfterEach
    void tearDown() throws Exception {
        if (store != null) {
            store.close();
        }
        Files.deleteIfExists(database);
    }

    @Test
    void returnsNewestRunsFirstAndRoundTripsEveryField() {
        TaskRunRecordData older = run(7L, "Intel", BASE, TaskRunOutcome.COMPLETED);
        TaskRunRecordData newer = new TaskRunRecordData(7L, "Farm", "Life Essence",
                BASE.plusMinutes(5), BASE.plusMinutes(6), TaskRunOutcome.COMPLETED, 1,
                "weekly scroll availability is unknown", BASE.plusMinutes(16));
        repository.append(older, null);
        repository.append(newer, null);

        List<TaskRunRecordData> recent = repository.findRecent(null, 10);

        assertEquals(List.of(newer, older), recent);
    }

    @Test
    void filtersByProfileAndHonoursTheLimit() {
        repository.append(run(7L, "Intel", BASE, TaskRunOutcome.COMPLETED), null);
        repository.append(run(8L, "Intel", BASE.plusMinutes(1), TaskRunOutcome.FAILED), null);
        repository.append(run(7L, "Bank", BASE.plusMinutes(2), TaskRunOutcome.COOLDOWN), null);

        List<TaskRunRecordData> profileSeven = repository.findRecent(7L, 10);
        assertEquals(List.of("Bank", "Intel"), profileSeven.stream().map(TaskRunRecordData::taskName).toList());
        assertTrue(profileSeven.stream().allMatch(row -> row.profileId() == 7L));

        assertEquals(1, repository.findRecent(null, 1).size());
        assertEquals(TaskRunOutcome.COOLDOWN, repository.findRecent(null, 1).getFirst().outcome());
    }

    @Test
    void appendPrunesRunsThatFinishedBeforeTheRetentionBoundary() {
        repository.append(run(7L, "Old", BASE.minusDays(8), TaskRunOutcome.COMPLETED), null);
        repository.append(run(7L, "Kept", BASE.minusDays(6), TaskRunOutcome.COMPLETED), null);

        int pruned = repository.append(run(7L, "New", BASE, TaskRunOutcome.COMPLETED), BASE.minusDays(7));

        assertEquals(1, pruned);
        assertEquals(List.of("New", "Kept"),
                repository.findRecent(null, 10).stream().map(TaskRunRecordData::taskName).toList());
    }

    @Test
    void findsRunsFinishedSinceTheWindowStartOldestFirst() {
        repository.append(run(7L, "Before", BASE.minusMinutes(1), TaskRunOutcome.COMPLETED), null);
        repository.append(run(7L, "Later", BASE.plusMinutes(10), TaskRunOutcome.COMPLETED), null);
        repository.append(run(7L, "AtStart", BASE, TaskRunOutcome.FAILED), null);
        repository.append(run(8L, "Other", BASE.plusMinutes(5), TaskRunOutcome.COMPLETED), null);

        assertEquals(List.of("AtStart", "Other", "Later"),
                repository.findFinishedSince(null, BASE).stream().map(TaskRunRecordData::taskName).toList());
        assertEquals(List.of("AtStart", "Later"),
                repository.findFinishedSince(7L, BASE).stream().map(TaskRunRecordData::taskName).toList());
    }

    @Test
    void boundsLongDetailAndKeepsAbsentNextRunAsNull() {
        String longDetail = "x".repeat(TaskRunRecord.MAX_DETAIL_LENGTH + 50);
        repository.append(new TaskRunRecordData(7L, "Farm", "Intel", BASE, BASE.plusSeconds(30),
                TaskRunOutcome.FAILED, 0, longDetail, null), null);

        TaskRunRecordData stored = repository.findRecent(7L, 1).getFirst();

        assertEquals(TaskRunRecord.MAX_DETAIL_LENGTH, stored.detail().length());
        assertTrue(stored.detail().endsWith("…"));
        assertNull(stored.nextRunAt());
    }

    private static TaskRunRecordData run(long profileId, String task, LocalDateTime finishedAt,
            TaskRunOutcome outcome) {
        return new TaskRunRecordData(profileId, "Farm", task, finishedAt.minusSeconds(20), finishedAt,
                outcome, 0, null, finishedAt.plusHours(1));
    }
}
