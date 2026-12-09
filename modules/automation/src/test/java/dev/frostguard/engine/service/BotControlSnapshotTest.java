package dev.frostguard.engine.service;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BotControlSnapshotTest {

    @Test
    void statusTextStaysCompactForManyAccounts() {
        List<BotControlSnapshot.AccountStatus> accounts = List.of(
                account("Alpha", true, "Intel", true),
                account("Beta", true, "Gather", false),
                account("Gamma", false, null, false));

        BotControlSnapshot.FleetStatus fleet = new BotControlSnapshot.FleetStatus(
                "ws", true, 2, 2, 1, 3, accounts);

        String text = BotControlSnapshot.formatStatusText(fleet);
        assertTrue(text.startsWith("Active · Running"));
        assertTrue(text.contains("2 enabled"));
        assertTrue(text.contains("Alpha"));
        assertTrue(text.contains("running Intel"));
        assertTrue(text.contains("Beta"));
        assertFalse(text.contains("Gamma"), "disabled accounts stay out of the status body");
        assertTrue(text.length() < 800, "fleet summary should stay short for Telegram");
    }

    @Test
    void accountLineShowsReadyNextTask() {
        BotControlSnapshot.TaskRef next = new BotControlSnapshot.TaskRef(
                7, "Pet Skills", LocalDateTime.now().minusMinutes(1), true, false);
        BotControlSnapshot.AccountStatus account = new BotControlSnapshot.AccountStatus(
                1, "Lil Mike", true, "0", "Hero", true, List.of(), 5, next);

        String line = BotControlSnapshot.formatAccountLine(account);
        assertTrue(line.contains("Lil Mike"));
        assertTrue(line.contains("ready"));
        assertTrue(line.contains("Pet Skills"));
        assertTrue(line.contains("5 queued"));
    }

    private static BotControlSnapshot.AccountStatus account(
            String name, boolean enabled, String executingName, boolean executing) {
        List<BotControlSnapshot.TaskRef> running = executing
                ? List.of(new BotControlSnapshot.TaskRef(1, executingName, null, true, true))
                : List.of();
        BotControlSnapshot.TaskRef next = (!executing && executingName != null)
                ? new BotControlSnapshot.TaskRef(2, executingName, LocalDateTime.now().plusMinutes(12), false, false)
                : null;
        return new BotControlSnapshot.AccountStatus(
                name.hashCode(), name, enabled, "1", "", true, running, executing ? 0 : 2, next);
    }
}
