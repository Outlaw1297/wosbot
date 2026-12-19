package dev.frostguard.engine.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.api.domain.TaskStateData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.schedule.TaskQueue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Localhost control bridge for TelegramWatcher and external monitors (Sentinel).
 *
 * Listens on {@code 127.0.0.1:{port}} only.
 *
 * <ul>
 *   <li>{@code POST /command} — Telegram forwarder (message / callback / ping)</li>
 *   <li>{@code GET /pid} — process identity for kill / health</li>
 *   <li>{@code GET /api/v1/status} — fleet running state + per-account tasks</li>
 *   <li>{@code GET /api/v1/accounts} — account list</li>
 *   <li>{@code GET /api/v1/accounts/{id}/queue} — one account queue detail</li>
 *   <li>{@code GET /api/v1/history?accountId=&limit=} — recent finished task runs, newest first</li>
 *   <li>{@code POST /api/v1/bot/start} — start automation</li>
 *   <li>{@code POST /api/v1/bot/stop} — stop automation (Telegram stop policy)</li>
 * </ul>
 *
 * API routes require a matching {@code workspaceId} query parameter or
 * {@code X-Frostguard-Workspace} header.
 */
public class WatcherCommandServer {

    private static final Logger logger = LoggerFactory.getLogger(WatcherCommandServer.class);

    private final int port;
    private final TelegramBotService botService;
    private final ObjectMapper mapper = new ObjectMapper();
    private final String workspaceId;
    private HttpServer server;

    public WatcherCommandServer(int port, TelegramBotService botService) {
        this.port = port;
        this.botService = botService;
        this.workspaceId = WorkspacePaths.current().identity();
    }

    public void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", port), 10);
        server.createContext("/command", this::handleCommandRequest);
        server.createContext("/pid", this::handlePidRequest);
        server.createContext("/api/v1/status", this::handleStatusRequest);
        server.createContext("/api/v1/accounts", this::handleAccountsRequest);
        server.createContext("/api/v1/history", this::handleHistoryRequest);
        server.createContext("/api/v1/bot/start", this::handleBotStartRequest);
        server.createContext("/api/v1/bot/stop", this::handleBotStopRequest);
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor());
        server.start();
        logger.info("WatcherCommandServer listening on 127.0.0.1:{}", port);
    }

    public void stop() {
        if (server != null) {
            server.stop(0);
            server = null;
            logger.info("WatcherCommandServer stopped.");
        }
    }

    public boolean isRunning() {
        return server != null;
    }

    private void handleCommandRequest(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }

        byte[] responseBytes;
        try {
            String body = new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            JsonNode req = mapper.readTree(body);
            if (!workspaceId.equals(req.path("workspaceId").asText())) {
                writeJson(exchange, 409, errorNode("workspace mismatch"));
                return;
            }
            String type = req.path("type").asText("message");
            long chatId = req.path("chatId").asLong(-1);

            if ("ping".equals(type)) {
                // Identity validation above is the complete ping operation.
            } else if (botService == null) {
                writeJson(exchange, 503, errorNode("Telegram command handler unavailable"));
                return;
            } else if ("callback".equals(type)) {
                String callbackId = req.path("callbackId").asText("");
                long messageId = req.path("messageId").asLong(-1);
                String data = req.path("data").asText("noop");
                botService.handleCallbackQuery(callbackId, chatId, messageId, data);
            } else {
                String text = req.path("text").asText("");
                botService.handleTextCommand(chatId, text);
            }

            responseBytes = "{\"ok\":true}".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(200, responseBytes.length);
            exchange.getResponseBody().write(responseBytes);
        } catch (Exception e) {
            logger.error("WatcherCommandServer: error handling request: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
            return;
        }
        exchange.close();
    }

    private void handlePidRequest(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }

        try {
            ObjectNode response = mapper.createObjectNode()
                    .put("pid", ProcessHandle.current().pid())
                    .put("workspaceId", workspaceId)
                    .put("botRunning", botService != null && botService.isAutomationRunning());
            writeJson(exchange, 200, response);
        } catch (Exception e) {
            logger.error("WatcherCommandServer: error handling PID request: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private void handleStatusRequest(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            boolean running = botService != null && botService.isAutomationRunning();
            BotControlSnapshot.FleetStatus fleet = BotControlSnapshot.capture(running);
            writeJson(exchange, 200, BotControlSnapshot.toJson(fleet, mapper));
        } catch (Exception e) {
            logger.error("WatcherCommandServer /api/v1/status failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private void handleAccountsRequest(HttpExchange exchange) throws IOException {
        String path = exchange.getRequestURI().getPath();
        if (path.endsWith("/queue") || path.matches(".*/accounts/\\d+/queue")) {
            handleAccountQueueRequest(exchange);
            return;
        }
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            boolean running = botService != null && botService.isAutomationRunning();
            BotControlSnapshot.FleetStatus fleet = BotControlSnapshot.capture(running);
            ObjectNode root = mapper.createObjectNode();
            root.put("ok", true);
            root.put("workspaceId", fleet.workspaceId());
            ArrayNode accounts = root.putArray("accounts");
            for (BotControlSnapshot.AccountStatus account : fleet.accounts()) {
                accounts.add(BotControlSnapshot.accountToJson(account, mapper, true));
            }
            writeJson(exchange, 200, root);
        } catch (Exception e) {
            logger.error("WatcherCommandServer /api/v1/accounts failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private void handleAccountQueueRequest(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            long profileId = parseAccountId(exchange.getRequestURI());
            if (profileId < 0) {
                writeJson(exchange, 400, errorNode("invalid account id"));
                return;
            }
            AccountDescriptor profile = findProfile(profileId);
            if (profile == null) {
                writeJson(exchange, 404, errorNode("account not found"));
                return;
            }
            TaskQueue queue = ScheduleService.obtain().getCoordinator().getQueue(profileId);
            ObjectNode root = mapper.createObjectNode();
            root.put("ok", true);
            root.put("workspaceId", workspaceId);
            root.put("id", profileId);
            root.put("name", profile.getName());
            root.put("enabled", Boolean.TRUE.equals(profile.getEnabled()));
            root.put("queueActive", queue != null && queue.isActive());
            ArrayNode tasks = root.putArray("tasks");
            for (TpDailyTaskEnum task : TpDailyTaskEnum.values()) {
                if (!TelegramBotService.isStandardQueueTask(task)) {
                    continue;
                }
                TaskStateData state = TaskManagementService.shared()
                        .lookupTaskState(profileId, task.getId());
                boolean scheduled = queue != null && queue.isTaskQueued(task);
                boolean executing = state != null && state.isExecuting();
                if (!scheduled && !executing && (state == null || state.getNextExecutionTime() == null)) {
                    continue;
                }
                ObjectNode row = tasks.addObject();
                row.put("taskId", task.getId());
                row.put("taskName", task.getName());
                row.put("scheduled", scheduled);
                row.put("executing", executing);
                if (state != null && state.getNextExecutionTime() != null) {
                    row.put("nextExecutionTime", state.getNextExecutionTime().toString());
                }
                if (state != null && state.getLastExecutionTime() != null) {
                    row.put("lastExecutionTime", state.getLastExecutionTime().toString());
                }
            }
            writeJson(exchange, 200, root);
        } catch (Exception e) {
            logger.error("WatcherCommandServer account queue failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private void handleHistoryRequest(HttpExchange exchange) throws IOException {
        if (!"GET".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            URI uri = exchange.getRequestURI();
            Long accountId = null;
            String accountParam = queryParam(uri, "accountId");
            if (accountParam != null && !accountParam.isBlank()) {
                try {
                    accountId = Long.parseLong(accountParam.trim());
                } catch (NumberFormatException invalid) {
                    writeJson(exchange, 400, errorNode("invalid accountId"));
                    return;
                }
            }
            int limit = 0;
            String limitParam = queryParam(uri, "limit");
            if (limitParam != null && !limitParam.isBlank()) {
                try {
                    limit = Integer.parseInt(limitParam.trim());
                } catch (NumberFormatException invalid) {
                    writeJson(exchange, 400, errorNode("invalid limit"));
                    return;
                }
            }
            List<TaskRunRecordData> runs = TaskRunHistoryService.obtain().recent(accountId, limit);
            writeJson(exchange, 200, historyToJson(runs, workspaceId, mapper));
        } catch (Exception e) {
            logger.error("WatcherCommandServer /api/v1/history failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    static ObjectNode historyToJson(List<TaskRunRecordData> runs, String workspaceId, ObjectMapper mapper) {
        ObjectNode root = mapper.createObjectNode();
        root.put("ok", true);
        root.put("workspaceId", workspaceId);
        root.put("retentionDays", TaskRunHistoryService.RETENTION.toDays());
        ArrayNode rows = root.putArray("runs");
        for (TaskRunRecordData run : runs) {
            ObjectNode row = rows.addObject();
            row.put("accountId", run.profileId());
            row.put("accountName", run.profileName());
            row.put("taskName", run.taskName());
            row.put("startedAt", run.startedAt().toString());
            row.put("finishedAt", run.finishedAt().toString());
            row.put("outcome", run.outcome().name());
            row.put("warningCount", run.warningCount());
            if (run.detail() != null) {
                row.put("detail", run.detail());
            }
            if (run.nextRunAt() != null) {
                row.put("nextRunAt", run.nextRunAt().toString());
            }
        }
        return root;
    }

    private void handleBotStartRequest(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            if (botService != null && botService.isAutomationRunning()) {
                writeJson(exchange, 200, mapper.createObjectNode()
                        .put("ok", true)
                        .put("botRunning", true)
                        .put("message", "already running"));
                return;
            }
            ScheduleService.obtain().launchEngine();
            writeJson(exchange, 200, mapper.createObjectNode()
                    .put("ok", true)
                    .put("botRunning", true)
                    .put("message", "started"));
        } catch (Exception e) {
            logger.error("WatcherCommandServer /api/v1/bot/start failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private void handleBotStopRequest(HttpExchange exchange) throws IOException {
        if (!"POST".equalsIgnoreCase(exchange.getRequestMethod())) {
            exchange.sendResponseHeaders(405, 0);
            exchange.close();
            return;
        }
        if (!authorizeApi(exchange)) {
            return;
        }
        try {
            if (botService != null && !botService.isAutomationRunning()) {
                writeJson(exchange, 200, mapper.createObjectNode()
                        .put("ok", true)
                        .put("botRunning", false)
                        .put("message", "already stopped"));
                return;
            }
            try {
                ScheduleService.obtain().haltEngineFromTelegram();
                writeJson(exchange, 200, mapper.createObjectNode()
                        .put("ok", true)
                        .put("botRunning", false)
                        .put("message", "stopped"));
            } catch (ScheduleService.IncompleteTaskShutdownException incomplete) {
                writeJson(exchange, 409, mapper.createObjectNode()
                        .put("ok", false)
                        .put("botRunning", true)
                        .put("error", "incomplete shutdown")
                        .put("message", incomplete.getMessage()));
            }
        } catch (Exception e) {
            logger.error("WatcherCommandServer /api/v1/bot/stop failed: {}", e.getMessage(), e);
            writeJson(exchange, 500, errorNode(e.getMessage()));
        }
    }

    private boolean authorizeApi(HttpExchange exchange) throws IOException {
        String provided = exchange.getRequestHeaders().getFirst("X-Frostguard-Workspace");
        if (provided == null || provided.isBlank()) {
            provided = queryParam(exchange.getRequestURI(), "workspaceId");
        }
        if (provided == null || !workspaceId.equals(provided.trim())) {
            writeJson(exchange, 409, errorNode("workspace mismatch"));
            return false;
        }
        return true;
    }

    private static String queryParam(URI uri, String name) {
        String query = uri.getRawQuery();
        if (query == null || query.isBlank()) {
            return null;
        }
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key = part.substring(0, eq);
            if (name.equals(key)) {
                return java.net.URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }

    private static long parseAccountId(URI uri) {
        String path = uri.getPath();
        // /api/v1/accounts/{id}/queue
        String[] parts = path.split("/");
        for (int i = 0; i < parts.length - 1; i++) {
            if ("accounts".equals(parts[i]) && i + 1 < parts.length) {
                try {
                    return Long.parseLong(parts[i + 1]);
                } catch (NumberFormatException ignored) {
                    return -1L;
                }
            }
        }
        return -1L;
    }

    private AccountDescriptor findProfile(long profileId) {
        List<AccountDescriptor> profiles = ProfileService.obtain().fetchAllAccounts();
        if (profiles == null) {
            return null;
        }
        for (AccountDescriptor profile : profiles) {
            if (profile.getId() != null && profile.getId() == profileId) {
                return profile;
            }
        }
        return null;
    }

    private ObjectNode errorNode(String message) {
        return mapper.createObjectNode()
                .put("ok", false)
                .put("error", message == null ? "error" : message);
    }

    private void writeJson(HttpExchange exchange, int status, ObjectNode body) throws IOException {
        byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        exchange.getResponseBody().write(bytes);
        exchange.close();
    }
}
