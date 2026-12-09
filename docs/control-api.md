# Frostguard local control API

Frostguard exposes a localhost-only HTTP API for monitors such as Sentinel.
It shares the same port as the Telegram watcher bridge
(`watcher/telegram-watcher.properties` → `localPort`, or the workspace-hashed
default from `WorkspacePaths.defaultLocalPort()`).

Bind address is always `127.0.0.1`. Auth is the workspace identity string
(SHA-256 of `"{channel}\n{absoluteRoot}"`), passed as:

- query: `?workspaceId=…`
- or header: `X-Frostguard-Workspace: …`

Mismatch returns HTTP 409.

The control server starts with the desktop/headless app even when Telegram is
disabled. Telegram replies still require a configured bot token.

## Endpoints

| Method | Path | Purpose |
|--------|------|---------|
| `GET` | `/pid` | `{ pid, workspaceId, botRunning }` |
| `POST` | `/command` | Telegram forwarder (`message` / `callback` / `ping`) |
| `GET` | `/api/v1/status` | Fleet summary: bot running, accounts, executing/queued tasks |
| `GET` | `/api/v1/accounts` | Same account rows as status |
| `GET` | `/api/v1/accounts/{id}/queue` | Scheduled/executing tasks for one account |
| `POST` | `/api/v1/bot/start` | `ScheduleService.launchEngine()` |
| `POST` | `/api/v1/bot/stop` | `haltEngineFromTelegram()` |

## Status payload

```json
{
  "ok": true,
  "workspaceId": "…",
  "botRunning": true,
  "enabledAccounts": 20,
  "activeQueues": 3,
  "executingTasks": 1,
  "queuedTasks": 50,
  "accounts": [
    {
      "id": 10,
      "name": "Lil Mike",
      "enabled": true,
      "emulatorNumber": "2",
      "characterName": "…",
      "queueActive": true,
      "queuedCount": 4,
      "executing": [{ "taskId": 12, "taskName": "Intel", "ready": true, "executing": true }],
      "nextTask": { "taskId": 5, "taskName": "Gather", "ready": false, "nextExecutionTime": "…" }
    }
  ]
}
```

## Sentinel notes

Prefer `/api/v1/status` over scraping Telegram replies or guessing from logs.
Keep using host process start/stop for `Frostguard.exe`; use `/api/v1/bot/start`
and `/api/v1/bot/stop` for automation run state once the app is up.
