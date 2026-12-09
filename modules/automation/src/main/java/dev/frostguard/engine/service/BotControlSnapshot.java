package dev.frostguard.engine.service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.schedule.TaskQueue;

/**
 * Read-only fleet snapshot shared by Telegram formatting and the localhost
 * control API. Built from live {@link ScheduleService} / profile / task state.
 */
public final class BotControlSnapshot {

    public record TaskRef(int taskId, String taskName, LocalDateTime nextExecutionTime, boolean ready,
            boolean executing) {
    }

    public record AccountStatus(
            long id,
            String name,
            boolean enabled,
            String emulatorNumber,
            String characterName,
            boolean queueActive,
            List<TaskRef> executing,
            int queuedCount,
            TaskRef nextTask) {
    }

    public record FleetStatus(
            String workspaceId,
            boolean botRunning,
            int enabledAccounts,
            int activeQueues,
            int executingTasks,
            int queuedTasks,
            List<AccountStatus> accounts) {
    }

    private BotControlSnapshot() {
    }

    public static FleetStatus capture(boolean botRunning) {
        List<AccountDescriptor> profiles = ProfileService.obtain().fetchAllAccounts();
        if (profiles == null) {
            profiles = List.of();
        }

        List<AccountStatus> accounts = new ArrayList<>();
        int enabledAccounts = 0;
        int activeQueues = 0;
        int executingTasks = 0;
        int queuedTasks = 0;

        for (AccountDescriptor profile : profiles) {
            boolean enabled = Boolean.TRUE.equals(profile.getEnabled());
            if (enabled) {
                enabledAccounts++;
            }

            TaskQueue queue = null;
            try {
                queue = ScheduleService.obtain().getCoordinator().getQueue(profile.getId());
            } catch (Exception ignored) {
                // Queue lookup can fail before the engine is fully up.
            }
            boolean queueActive = queue != null && queue.isActive();
            if (queueActive) {
                activeQueues++;
            }

            List<TaskRef> executing = List.of();
            TaskRef nextTask = null;
            int queuedForAccount = 0;

            if (queue != null) {
                TaskQueue.FleetTaskPeek peek = queue.peekFleetTasks();
                queuedForAccount = Math.max(0, peek.queuedCount());
                queuedTasks += queuedForAccount;
                if (peek.executing() != null && TelegramBotService.isStandardQueueTask(peek.executing())) {
                    executing = List.of(toRef(peek.executing(), null, true, true));
                    executingTasks++;
                }
                if (peek.next() != null && TelegramBotService.isStandardQueueTask(peek.next())) {
                    LocalDateTime nextAt = peek.nextExecutionTime();
                    boolean ready = nextAt != null && !LocalDateTime.now().isBefore(nextAt);
                    nextTask = toRef(peek.next(), nextAt, ready, false);
                }
            }

            accounts.add(new AccountStatus(
                    profile.getId() == null ? -1L : profile.getId(),
                    Objects.toString(profile.getName(), ""),
                    enabled,
                    Objects.toString(profile.getEmulatorNumber(), ""),
                    Objects.toString(profile.getCharacterName(), ""),
                    queueActive,
                    executing,
                    queuedForAccount,
                    nextTask));
        }

        accounts.sort(Comparator
                .comparing(AccountStatus::enabled).reversed()
                .thenComparing(AccountStatus::name, String.CASE_INSENSITIVE_ORDER));

        return new FleetStatus(
                WorkspacePaths.current().identity(),
                botRunning,
                enabledAccounts,
                activeQueues,
                executingTasks,
                queuedTasks,
                List.copyOf(accounts));
    }

    private static TaskRef toRef(TpDailyTaskEnum task, LocalDateTime next, boolean ready, boolean executing) {
        return new TaskRef(task.getId(), task.getName(), next, ready, executing);
    }

    public static ObjectNode toJson(FleetStatus fleet, ObjectMapper mapper) {
        ObjectNode root = mapper.createObjectNode();
        root.put("ok", true);
        root.put("workspaceId", fleet.workspaceId());
        root.put("botRunning", fleet.botRunning());
        root.put("enabledAccounts", fleet.enabledAccounts());
        root.put("activeQueues", fleet.activeQueues());
        root.put("executingTasks", fleet.executingTasks());
        root.put("queuedTasks", fleet.queuedTasks());
        ArrayNode accounts = root.putArray("accounts");
        for (AccountStatus account : fleet.accounts()) {
            accounts.add(accountToJson(account, mapper, true));
        }
        return root;
    }

    public static ObjectNode accountToJson(AccountStatus account, ObjectMapper mapper, boolean includeTasks) {
        ObjectNode node = mapper.createObjectNode();
        node.put("id", account.id());
        node.put("name", account.name());
        node.put("enabled", account.enabled());
        node.put("emulatorNumber", account.emulatorNumber());
        node.put("characterName", account.characterName());
        node.put("queueActive", account.queueActive());
        node.put("queuedCount", account.queuedCount());
        ArrayNode executing = node.putArray("executing");
        if (includeTasks) {
            for (TaskRef task : account.executing()) {
                executing.add(taskToJson(task, mapper));
            }
            if (account.nextTask() != null) {
                node.set("nextTask", taskToJson(account.nextTask(), mapper));
            } else {
                node.putNull("nextTask");
            }
        }
        return node;
    }

    public static ObjectNode taskToJson(TaskRef task, ObjectMapper mapper) {
        ObjectNode node = mapper.createObjectNode();
        node.put("taskId", task.taskId());
        node.put("taskName", task.taskName());
        node.put("ready", task.ready());
        node.put("executing", task.executing());
        if (task.nextExecutionTime() != null) {
            node.put("nextExecutionTime", task.nextExecutionTime().toString());
        } else {
            node.putNull("nextExecutionTime");
        }
        return node;
    }

    /** Compact plain-text fleet summary for Telegram /status. */
    public static String formatStatusText(FleetStatus fleet) {
        StringBuilder sb = new StringBuilder();
        sb.append(fleet.botRunning() ? "Active · Running" : "Stopped").append('\n');
        sb.append(fleet.enabledAccounts()).append(" enabled");
        if (fleet.botRunning()) {
            sb.append(" · ").append(fleet.activeQueues()).append(" queues");
            sb.append(" · ").append(fleet.executingTasks()).append(" running");
            sb.append(" · ").append(fleet.queuedTasks()).append(" queued");
        }
        sb.append("\n\n");

        List<AccountStatus> visible = fleet.accounts().stream()
                .filter(AccountStatus::enabled)
                .toList();
        if (visible.isEmpty()) {
            sb.append("No enabled accounts.");
            return sb.toString();
        }

        for (AccountStatus account : visible) {
            sb.append(formatAccountLine(account)).append('\n');
        }
        return sb.toString().stripTrailing();
    }

    static String formatAccountLine(AccountStatus account) {
        StringBuilder line = new StringBuilder();
        line.append(account.name());
        if (account.characterName() != null && !account.characterName().isBlank()) {
            line.append(" (").append(account.characterName()).append(')');
        }
        line.append(" · ");
        if (!account.executing().isEmpty()) {
            line.append("running ");
            line.append(account.executing().get(0).taskName());
            if (account.executing().size() > 1) {
                line.append(" +").append(account.executing().size() - 1);
            }
        } else if (account.nextTask() != null) {
            TaskRef next = account.nextTask();
            if (next.ready()) {
                line.append("ready · ").append(next.taskName());
            } else if (next.nextExecutionTime() != null) {
                line.append("next ").append(next.taskName())
                        .append(' ').append(shortCountdown(next.nextExecutionTime()));
            } else {
                line.append("queued · ").append(next.taskName());
            }
            if (account.queuedCount() > 1) {
                line.append(" · ").append(account.queuedCount()).append(" queued");
            }
        } else if (account.queueActive()) {
            line.append("idle");
        } else {
            line.append("no queue");
        }
        return line.toString();
    }

    static String shortCountdown(LocalDateTime when) {
        long secs = ChronoUnit.SECONDS.between(LocalDateTime.now(), when);
        if (secs <= 0) {
            return "now";
        }
        if (secs < 60) {
            return secs + "s";
        }
        if (secs < 3600) {
            return (secs / 60) + "m";
        }
        if (secs < 86400) {
            return (secs / 3600) + "h " + ((secs % 3600) / 60) + "m";
        }
        return (secs / 86400) + "d";
    }
}
