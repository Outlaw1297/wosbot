package dev.frostguard.data.repository;

import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.data.access.DataStore;
import dev.frostguard.data.entity.TaskRunRecord;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

public class TaskRunHistoryRepository {

    private static volatile TaskRunHistoryRepository instance;

    private final DataStore store;

    public TaskRunHistoryRepository(DataStore store) {
        this.store = Objects.requireNonNull(store);
    }

    public static TaskRunHistoryRepository getRepository() {
        TaskRunHistoryRepository current = instance;
        if (current != null) {
            return current;
        }
        synchronized (TaskRunHistoryRepository.class) {
            if (instance == null) {
                instance = new TaskRunHistoryRepository(DataStore.getInstance());
            }
            return instance;
        }
    }

    /**
     * Stores one run and, in the same transaction, deletes runs that finished
     * before {@code pruneBefore} so the table stays bounded without a separate job.
     *
     * @return the number of pruned rows
     */
    public int append(TaskRunRecordData run, LocalDateTime pruneBefore) {
        Objects.requireNonNull(run);
        return store.withinTransaction(entityManager -> {
            entityManager.persist(TaskRunRecord.from(run));
            if (pruneBefore == null) {
                return 0;
            }
            return entityManager.createQuery(
                            "DELETE FROM TaskRunRecord r WHERE r.finishedAt < :pruneBefore")
                    .setParameter("pruneBefore", pruneBefore)
                    .executeUpdate();
        });
    }

    /** Newest runs first; {@code profileId} null means every profile. */
    public List<TaskRunRecordData> findRecent(Long profileId, int limit) {
        int boundedLimit = Math.max(1, limit);
        return store.readOnly(entityManager -> {
            String filter = profileId == null ? "" : " WHERE r.profileId = :profileId";
            var query = entityManager.createQuery(
                            "SELECT r FROM TaskRunRecord r" + filter
                                    + " ORDER BY r.finishedAt DESC, r.startedAt DESC",
                            TaskRunRecord.class)
                    .setMaxResults(boundedLimit);
            if (profileId != null) {
                query.setParameter("profileId", profileId);
            }
            return query.getResultList().stream().map(TaskRunRecord::toData).toList();
        });
    }

    /**
     * Every run that finished at or after {@code since}, oldest first; retention
     * pruning bounds the result. {@code profileId} null means every profile.
     */
    public List<TaskRunRecordData> findFinishedSince(Long profileId, LocalDateTime since) {
        Objects.requireNonNull(since);
        return store.readOnly(entityManager -> {
            String profileFilter = profileId == null ? "" : " AND r.profileId = :profileId";
            var query = entityManager.createQuery(
                            "SELECT r FROM TaskRunRecord r WHERE r.finishedAt >= :since" + profileFilter
                                    + " ORDER BY r.finishedAt ASC, r.startedAt ASC",
                            TaskRunRecord.class)
                    .setParameter("since", since);
            if (profileId != null) {
                query.setParameter("profileId", profileId);
            }
            return query.getResultList().stream().map(TaskRunRecord::toData).toList();
        });
    }
}
