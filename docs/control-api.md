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
| `GET` | `/api/v1/history` | Recent finished task runs, newest first (`accountId`, `limit` optional) |
| `GET` | `/api/v1/history/stats` | Run statistics for the dashboard (`window` = `24h`, `3d` or `7d`; `accountId` optional) |
| `GET` | `/dashboard` | Run statistics page; static, reads the workspace identity from `/pid` |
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

## History payload

`TaskQueue` records every task run it executes in `task_run_history`; rows
older than seven days are pruned when a new run is stored. Runs skipped before
execution (Bear Trap deferral, skipped Initialize) and runs interrupted by
shutdown are not recorded. `limit` defaults to 15 and is capped at 200.

```json
{
  "ok": true,
  "workspaceId": "…",
  "retentionDays": 7,
  "runs": [
    {
      "accountId": 3,
      "accountName": "Farm 1",
      "taskName": "Life Essence",
      "startedAt": "2026-12-18T19:34:15.484",
      "finishedAt": "2026-12-18T19:34:42.189",
      "outcome": "COMPLETED",
      "warningCount": 0,
      "nextRunAt": "2026-12-19T01:34:39"
    }
  ]
}
```

`outcome` is `COMPLETED`, `PREEMPTED`, `COOLDOWN`, or `FAILED`. A completed
run that logged warnings or errors keeps `COMPLETED` with a non-zero
`warningCount` and the first message as `detail`, so a routine that returns
with an unknown outcome is visible without being reported as success or
failure. Failed, preempted, and cooldown runs carry the exception or
preemption reason as `detail`. `nextRunAt` is absent when the task left the
queue. Times are the bot PC's local time. Telegram `/recent [account]`
formats the same rows.

## Statistics payload and dashboard

`/api/v1/history/stats` summarizes the same rows over a window aligned to the
bot PC's clock: `24h` uses 24 hourly buckets, `3d` twelve 6-hour buckets and
`7d` seven days, with the newest bucket containing the current time. Every
tally (`totals`, each `timeline` bucket, each `tasks` and `accounts` row) has
`runs`, `clean`, `warned`, `preempted`, `cooldown`, `failed`, `busySeconds`,
`averageSeconds`, `maxSeconds` and, when it has runs, `lastFinishedAt`. A
completed run with warnings counts as `warned`, never `clean`. `issues` groups
non-clean runs by task, result and message (digits ignored, latest wording
kept), most frequent first, at most 12.

The desktop header's chart button opens `http://127.0.0.1:{port}/dashboard`,
which the app also logs when the control server starts. The page refreshes
every minute, keeps the selected range and account in its query string, and
loads nothing from outside the app. It is only served when the `Host` header
names this loopback port, so a page on a rebound public hostname cannot load
it.

## Sentinel notes

Prefer `/api/v1/status` over scraping Telegram replies or guessing from logs.
Keep using host process start/stop for `Frostguard.exe`; use `/api/v1/bot/start`
and `/api/v1/bot/stop` for automation run state once the app is up.
