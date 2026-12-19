package dev.frostguard.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class WatcherCommandServerHistoryJsonTest {

    @Test
    void historyPayloadKeepsOutcomeWarningsAndOmitsAbsentFields() {
        LocalDateTime finished = LocalDateTime.of(2026, 12, 18, 19, 34, 42);
        List<TaskRunRecordData> runs = List.of(
                new TaskRunRecordData(3L, "Farm", "Life Essence", finished.minusSeconds(27), finished,
                        TaskRunOutcome.COMPLETED, 1, "weekly scroll availability is unknown",
                        finished.plusHours(6)),
                new TaskRunRecordData(3L, "Farm", "Gift Codes", finished.minusMinutes(2),
                        finished.minusMinutes(1), TaskRunOutcome.COMPLETED, 0, null, null));

        JsonNode root = WatcherCommandServer.historyToJson(runs, "ws", new ObjectMapper());

        assertEquals("ws", root.path("workspaceId").asText());
        assertEquals(7, root.path("retentionDays").asInt());
        JsonNode first = root.path("runs").get(0);
        assertEquals(3L, first.path("accountId").asLong());
        assertEquals("COMPLETED", first.path("outcome").asText());
        assertEquals(1, first.path("warningCount").asInt());
        assertEquals("weekly scroll availability is unknown", first.path("detail").asText());
        assertEquals("2026-12-19T01:34:42", first.path("nextRunAt").asText());
        JsonNode second = root.path("runs").get(1);
        assertFalse(second.has("detail"));
        assertFalse(second.has("nextRunAt"));
    }
}
