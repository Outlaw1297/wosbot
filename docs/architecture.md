# Frostguard Architecture

This document gives a high-level map of the codebase for developers who need to find the right layer before changing behavior. Frostguard is a Java 21 multi-module Maven application that drives Android emulators for Whiteout Survival automation.

## System Blocks

```mermaid
flowchart TD
    User[Developer or Operator] --> App[modules/desktop<br/>JavaFX or headless launcher]
    App --> Engine[modules/automation<br/>services, scheduler, helpers]
    App --> Tasks[modules/tasks<br/>built-in routines]
    App --> Watcher[modules/watcher<br/>Telegram watcher jar]
    App --> Update[modules/update<br/>manifest, policy, verified download, handoff]

    Engine --> Data[modules/persistence<br/>SQLite and repositories]
    Engine --> Vision[modules/vision<br/>OCR and template matching]
    Engine --> Api[modules/api<br/>shared contracts]
    Tasks --> Engine
    Tasks --> Api
    Vision --> Api
    Data --> Api

    Engine --> Android[Android emulator<br/>ADB, screenshots, input]
    Vision --> Templates[Template PNG resources]
```

The main design rule is: UI code configures and observes automation; engine code schedules and coordinates it; task code contains game-specific business behavior; vision/data modules provide lower-level capabilities.

## Dependency Direction

Dependencies should stay mostly downward:

```mermaid
flowchart LR
    fg_app[modules/desktop] --> fg_engine[modules/automation]
    fg_app --> fg_tasks[modules/tasks]
    fg_app --> fg_vision[modules/vision]
    fg_app --> fg_api[modules/api]
    fg_app --> fg_update[modules/update]

    fg_tasks --> fg_engine
    fg_tasks --> fg_api

    fg_engine --> fg_api
    fg_engine --> fg_data[modules/persistence]
    fg_engine --> fg_vision

    fg_data --> fg_api
    fg_vision --> fg_api
    fg_update --> fg_api
    fg_watcher[modules/watcher] -. standalone .-> watcher_runtime[Telegram runtime]
```

Do not put game task business logic in `modules/desktop`; do not put UI concepts in `modules/automation` or `modules/tasks`.

| Module | Maven artifact | Responsibility |
|---|---|---|
| `modules/api` | `frostguard-api` | Cross-module contracts and domain values |
| `modules/persistence` | `frostguard-persistence` | SQLite, Hibernate, entities, and repositories |
| `modules/vision` | `frostguard-vision` | OCR, OpenCV, templates, and vision assets |
| `modules/automation` | `frostguard-automation` | Emulator control, scheduling, and reusable interactions |
| `modules/tasks` | `frostguard-tasks` | Game-specific automation routines |
| `modules/desktop` | `frostguard-desktop` | JavaFX UI and desktop entry points |
| `modules/watcher` | `frostguard-watcher` | Companion watcher process |
| `modules/update` | `frostguard-update` | Release manifest, version/channel policy, verified download, and installer handoff |
| `packaging/desktop` | `frostguard-desktop-package` | Platform packaging inputs and output verification |

### Update Layer

`modules/update` owns the platform-neutral update trust boundary:

- strict schema-versioned manifest parsing;
- Ed25519 verification of the exact manifest payload against the project public
  key embedded in every eligible build;
- semantic-version, channel, operating-system, and architecture selection;
- restart-safe downloads below the selected workspace cache;
- byte-size and SHA-256 verification;
- optional build-pinned Windows Authenticode verification and token-authorized
  external handoff with passive installer execution and workspace-aware restart.

The desktop module owns presentation and runtime shutdown. Update code does not
depend on JavaFX, persistence, scheduling, or GitHub APIs. Development and
PR-test identities are rejected before manifest discovery.

## Logical Decomposition

### API Layer

`modules/api` contains stable cross-module contracts:

- `TpDailyTaskEnum`, `ConfigurationKeyEnum`, and related enums define task and configuration identifiers.
- `AccountDescriptor`, `TaskStateData`, `DailyTaskStatusData`, `PointData`, `AreaData`, and `ImageSearchResultData` carry state between modules.
- `TemplatesEnum` maps logical template names to classpath resources declared in `modules/api/src/main/resources/config/templates.properties`.

Use this module for shared data shapes only. It should not depend on services, JavaFX, repositories, or emulator code.

### Data Layer

`modules/persistence` owns persistence:

- `DataStore` and `DataSeeder` initialize the SQLite/Hibernate runtime.
- `Profile`, `Config`, `DailyTask`, and related entities model persisted state.
- `ProfileRepository`, `ConfigRepository`, and `DailyTaskRepository` expose repository operations.

Engine services are the normal callers. UI controllers should prefer engine services over direct repository access.

### Vision Layer

`modules/vision` owns low-level image and OCR primitives:

- `OpenCvPatternLocator` loads OpenCV and performs template matching.
- `CloseCrossDetector` searches a predefined screen region or caller-supplied
  area for light close-cross controls and returns full-frame bounds and center;
  it does not interact with the emulator.
- `TesseractOcrProvider` integrates Tess4J/Tesseract.
- `ResilientOcrExecutor` adds retry and validation behavior around OCR extraction.
- PNG templates live under `modules/vision/src/main/resources/templates`.

Task-facing code should usually call `TemplateSearchHelper` or `BotOcrEngine` from `modules/automation`, not raw vision utilities directly.

### Engine Layer

`modules/automation` is the application core:

- `ScheduleService` starts/stops automation, loads profiles/configuration, restores schedules, and publishes bot/queue state.
- `TaskDispatcher` owns per-profile `TaskQueue` instances and starts queue threads.
- `TaskQueue` selects ready tasks, executes them, records task state, handles rescheduling, and manages preemption.
  With another enabled profile, a visit ends when no queued task is due, or when the profile has held the emulator for the configured idle minutes. Due tasks stay due and run on the next turn. A short cooldown is pushed to that idle limit so the profile does not take the emulator back early. A longer cooldown keeps its time. The profile then goes to the back of the queue. A profile that has sat idle with no slot for the same limit joins the queue and is started on its turn. Same-emulator character-switch handoff keeps the device only when no other emulator already needs the global `MAX_RUNNING_EMULATORS` lease — either as a queued waiter or as an enabled profile with due work that has not acquired yet; otherwise the donor releases that lease so those profiles can run. A finished visit also keeps the device when it will be needed within two minutes (`ProfilePassPolicy.DEVICE_REUSE_WINDOW`): it hands off to a same-emulator sibling whose next non-Initialize task is that close, or keeps the device for its own next task when no sibling is overdue or due earlier. The same other-emulator demand still forces the release. Closing and relaunching MuMu for work seconds away took about a minute per boot, sometimes never rendered, and leaked `MuMuNxMain` threads. A profile with due work wakes into the global slot queue immediately instead of waiting out the idle-minute requeue first. A profile alone still uses the idle window. The max-active-time cap can still end a visit early.
  `EmulatorSlotQueue` serves waiting profiles with urgent Bear Trap work first, then urgent city shield work, then everyone else. Within each group the profile that released its slot longest ago goes first, then higher profile priority. `QueuedWorkUrgency` derives urgency from the profile's queued tasks, and the queue re-evaluates every waiter once a second. An urgent profile also skips waiting for siblings on its emulator. `UrgentSlotAllowance` allows two such slots per need so that failing profiles cannot take every free slot. Before this, urgency only added to profile priority, which never outranked the release order: on 30 Dec 2026 every free slot before a trap went to ordinary profiles. Running profiles on other emulators are not interrupted, except for a Bear Trap shared across emulators: there `BearTrapFleetOrder` grants one turn per slot, and `TaskQueue` releases the slot of a profile without a turn, or of one ordinary profile per waiting turn, between tasks. See `docs/task/bear-trap.md`.
  `PROFILE_SWITCH_WAIT_MINUTES_INT` (global, 0 to 60, 0 is off) lets routine tasks gather before they cause a change of accounts (`ProfileSwitchWait`). A profile without the emulator asks for it once one of its tasks has waited that long, or at once for a task that must not wait: startup, Bear Trap, Polar Terror, manual rally joins, city shields, custom tasks, and tasks an operator started. No wait reaches into the last stretch before the daily reset. The profile that is signed in stays signed in meanwhile and runs its own tasks as they come due. It still leaves when another emulator needs the slot or when nothing on its emulator comes up within the wait. The turn limit then ends a visit only when another profile is ready, and the idle-minute requeue is not used. On 29-30 Dec 2026 seven profiles needed 197 changes and 231 minutes of sign-ins for 188 minutes of tasks in one night.
  After a profile releases or hands off its lease, the next lease runs Initialize before any normal task, including custom tasks that outrank it and the idle requeue path. Profiles with Skip Tutorial enabled are exempt.
  An unexpected error in the scheduler loop is logged with its stack trace and retried with a growing delay (`SchedulerFailurePolicy`) instead of ending the queue. After three failures in a row the queue releases its emulator, and siblings neither hand it the emulator nor wait for its turn until its loop succeeds again. The same holds for a paused queue and for one waiting to retry a failed start: that visit counts as its turn, so finished siblings keep running, and a handoff cannot cut its cooldown short. Before that, one profile whose startup stayed blocked left its siblings idle for a whole night (22 Dec 2026).
- `DelayedTask` is the base class for all Java automation tasks.
- Helper classes such as `NavigationHelper`, `MarchHelper`, `StaminaHelper`, and `TemplateSearchHelper` provide reusable game operations.
- Profile active hours (`ACTIVE_HOURS_WEEKDAY_STRING`, `ACTIVE_HOURS_WEEKEND_STRING`, edited in the profile dialog) are allowed windows in PC local time, resolved by `ProfileActiveHours`. A window ending at or before its start crosses midnight and belongs to the day it starts on; blank means all day, and an unparseable value restricts nothing. Outside the hours `TaskQueue` moves every queued task due before the next opening to that opening and hands off or releases the emulator. The move is not a run and is kept in memory only: the saved schedule stays the task's own, so when the hours open, change or are removed, while running or across a restart, the task is due when it would have been. `executeTask` repeats the check so a task enqueued later is deferred the same way. A task already running when the hours close finishes; manual Run now and Bear Trap also wait. With `BEAR_TRAP_OUTSIDE_HOURS_BOOL` (per profile, off by default) `BearTrapOutsideHours` opens the closed hours for Initialize and Bear Trap from the arrival until the trap ends. `EmulatorController` does not count that emulator against `MAX_RUNNING_EMULATORS_INT`, and profiles on other emulators neither wait for it nor close theirs for it.
- Services such as `ProfileService`, `ConfigService`, `TaskManagementService`, `LoggingService`, and `StatisticsService` coordinate shared state.
- `ActionRequiredIncidentService` persists deduplicated operator-action failures
  for both headless and desktop runs; JavaFX observes it but is not a dependency.
- `TaskFailureIncidentService` persists consecutive stable task-failure streaks,
  escalates them after a caller-owned retry budget, and recovers incidents after
  a successful execution.
- `TaskRunHistoryService` keeps a seven-day `task_run_history` of runs the
  queue executed (outcome, warning count, first warning or failure reason, next
  run) for Telegram `/recent` and `GET /api/v1/history`. `TaskRunStatistics`
  aggregates it for the local `/dashboard` page served by the control server.
- `EmulatorController` is the gateway for ADB/device actions, screenshots, taps, swipes, process checks, and emulator lifecycle operations. Optional staggered startup serializes profile bring-up so the next emulator does not launch until ADB reports the game package running on the previous starter (`STAGGERED_EMULATOR_STARTUP_BOOL`, with `EMULATOR_LAUNCH_DELAY_MS_INT` as the wait cap). A Bear Trap account from arrival through the end of the trap skips that wait and the launch lock, so trap cold starts can overlap up to the slot limit. Other accounts stay serialized.
- When ADB retries fail, `EmulatorInstance` restarts the instance once. It waits up to 30 seconds for the shutdown to take effect. A hung MuMu instance keeps reporting `start_finished` and ignores `shutdown_player`, so MuMu then force-closes the instance's own process, found by the VM name on its command line (`--vm MuMuPlayerGlobal-15.0-0`). The pid from `MuMuManager info` is only a fallback: for a hung instance it named a process that did not exist, and the close was skipped as already exited (22 Dec 2026). It never closes the shared `MuMuNxMain` window. After three restarts in a row that do not bring ADB back, recovery for that instance pauses for 15 minutes, and ADB actions fail fast in the meantime.
- A failing ADB action restarts the shared bridge only when no other emulator is online; otherwise only that device reconnects. Outside startup, an action on an emulator that reports stopped and is unreachable over ADB fails at once, and the queue runs Initialize. Both signals are required because LDPlayer sometimes reports a usable instance as stopped.
- Every `EmulatorController.closeEmulator` call (end of a profile pass, the unowned-emulator sweep, a failed character switch, Telegram) uses the same stop step: shutdown, a 30-second stop wait, then the forced close. Without it a hung instance survived every pass-end close, and the next pass reused it.
- Initialization and Skip Tutorial start a stopped emulator through `EmulatorStartup`: one launch, then only polling for 3 minutes. MuMu can stay in `stopping` and ignore `launch_player`, so a launch that never reports running is followed by one forced close and one more launch; after that the profile yields the slot for 15 minutes. Every run checks the emulator again because the queue reuses these task instances.
- MuMu launches wait until the instance has been closed for 10 seconds (`MuMuRelaunchPause`). From 21 to 26 Dec 2026, launches within 10 seconds of the close froze in 23% of 226 cases, later ones in 16% of 762. With the pause 15% of 195 launches froze, against 17% of 988 before it: too small a difference to show that it helps, and it does not cure the freezes.
- When three screenshots in a row time out without a byte, or at least three ADB commands time out before a recovery restart, `MuMuFreezeRecorder` saves the thread stacks of the instance's own process and its newest MuMu logs under `logs/emulator-freeze/<UTC time>-emulator-<n>/`, once per launch, before any recovery closes it. The ten newest recordings are kept. The dumps hold stack memory, so do not share them unreviewed.
- Each MuMu `player_state` probe leaks about 1.3 threads in `MuMuNxMain` (121,808 threads and 12 GB after two days, which made Windows process listing take 24 seconds). Observers ask `isRunningCached`, a 5-second cache that a close or launch clears: the ADB pre-check, the global monitor (only for devices a profile holds, once per device per cycle), the reconnect check and the unowned-emulator sweep (once per emulator). Launch, slot reuse, startup polling and stop waits still probe live.
- The cache slows the leak but does not stop it. Right before a MuMu launch, at most every 10 minutes, the bot reads MuMuNxMain's thread count from WMI. At 20,000 threads it closes MuMuNxMain, but only when no MuMu instance process (`MuMuNxDevice`, `MuMuPlayer`, `MuMuVMMHeadless`) is running on the PC, including one the operator started.

### Task Layer

`modules/tasks` contains game-specific routines grouped by domain:

- `alliance`, `city`, `combat`, `dailies`, `economy`, `events`, `exploration`, `heroes`, `lifecycle`, `pets`.
- Each routine extends `DelayedTask` and implements `execute()`.
- `TaskRegistrations.initialize()` registers the task factory with `DelayedTaskRegistry`.

To add a built-in task, add the routine in `modules/tasks`, add or reuse a `TpDailyTaskEnum`, then register it in `TaskRegistrations`.

### UI Layer

`modules/desktop` contains the JavaFX screens and application entry points:

- `Main` initializes logging, analytics, task registrations, and launches JavaFX or headless mode.
- `LauncherLayoutController` wires major panels together.
- Panel controllers under `dev.frostguard.app.panel.*` edit configuration and call engine services.
- Scheduler UI controllers call `ScheduleService`, `TaskManagementService`, and `TaskQueue` APIs.
- Task Builder UI creates `AutomationStep` graphs and delegates generation/import/save to `TaskBuilderService`.

FXML and CSS resources live in `modules/desktop/src/main/resources/layout` and `modules/desktop/src/main/resources/styles`.
The launcher status bar owns the notification bell and hosts the in-window
notification drawer; incident lifecycle and storage remain below the UI layer.

## Runtime Decomposition

At runtime, one process owns one exclusive workspace, then contains the JavaFX
app or headless bootstrap, shared singleton services, and one task queue per
enabled profile. `WorkspaceSession` creates and locks the workspace before
logging or persistence initializes. All mutable state is resolved through
`WorkspacePaths`; the installation and caller working directory are read-only
runtime inputs.

Installed defaults are `~/.frostguard/workspaces/<channel>/<name>`. Source and
IDE launches detected inside a repository use its ignored `.frostguard-dev/`
workspace. SQLite, logs, custom tasks, diagnostic/cache output, and Telegram
watcher configuration and locking belong to that selected workspace. The
watcher passes the same workspace identity to any bot process it launches.
Program and Task templates are workspace JSON under `config/program-templates/`
and `config/task-templates/`. They copy allowlisted task/feature profile
settings through a batched profile config write; identity fields and runtime
progress keys are never part of a template apply.
The desktop/headless process also opens a localhost control server on that
workspace port (`/pid`, Telegram `/command`, and `/api/v1/*` fleet status /
start-stop). See `docs/control-api.md`.

```mermaid
sequenceDiagram
    participant Main
    participant Tasks as TaskRegistrations
    participant UI as FXApp or HeadlessApp
    participant Scheduler as ScheduleService
    participant Dispatcher as TaskDispatcher
    participant Queue as TaskQueue per profile
    participant Emulator as EmulatorController
    participant DB as modules/persistence repositories

    Main->>Tasks: initialize registry
    Main->>UI: start selected frontend
    UI->>Scheduler: launchEngine()
    Scheduler->>Emulator: initialize()
    Scheduler->>DB: load global config and enabled profiles
    loop enabled profiles
        Scheduler->>Dispatcher: registerAccount(profile)
        Scheduler->>Queue: enqueue Initialize and configured tasks
        Scheduler->>Queue: enqueue enabled custom tasks
    end
    Scheduler->>Dispatcher: startAll()
    loop queue tick
        Queue->>Queue: choose runnable task
        Queue->>Emulator: screenshots, taps, swipes
        Queue->>DB: persist next execution
    end
```

Each `TaskQueue` chooses runnable tasks by priority and schedule, executes
`DelayedTask.run()`, records state, persists the next execution through
`ScheduleService`, and re-enqueues recurring tasks. Task-facing helpers wrap
emulator control, template matching, and OCR so routines do not depend directly
on low-level providers.

## Task Contract

Built-in and runtime-loaded tasks extend `DelayedTask`. Important hooks:

- `execute()` contains task-specific business logic.
- `getRequiredStartLocation()` tells `NavigationHelper` where the game should be before execution.
- `consumesStamina()`, `provideDailyMissionProgress()`, and `acceptsInjections()` adjust scheduler/helper behavior.
- `getDistinctKey()` differentiates custom tasks or multiple logical tasks with the same enum.
- `reschedule(...)`, `setRecurring(...)`, and `clearSchedule()` control future execution.

Built-in tasks are created through `DelayedTaskRegistry` and
`TaskRegistrations`. Runtime custom tasks are compiled and loaded by
`CustomTaskService`; optional settings use `CustomTaskConfigurable`. Live and
startup scheduling should go through `ScheduleService.scheduleCustomTask(...)`.

## Cross-Cutting Runtime Features

- Preemption: `GlobalMonitorService` registers `PreemptionRule` instances. `TaskQueue` attaches preemption tokens so long-running tasks can be interrupted safely.
- Injection: idle or sleeping tasks can execute `InjectionRule` work, such as alliance help or furnace upgrade checks.
- Navigation: `DelayedTask.run()` validates the game process and delegates screen correction to `NavigationHelper` before `execute()`.
- OCR and image matching: tasks use `BotOcrEngine`, `ResilientOcrExecutor`, and `TemplateSearchHelper`; those wrap `modules/vision`.
- Logging and metrics: task logs flow through `LoggingService`, profile-aware SLF4J logging, `TaskManagementService`, and `StatisticsService`.

## Build and Packaging

The root `pom.xml` controls Java 21, dependency versions, plugin versions, and module order.

```mermaid
flowchart TD
    RootPom[root pom.xml<br/>versions and reactor order] --> ApiJar[modules/api jar]
    RootPom --> DataJar[modules/persistence jar]
    RootPom --> VisionJar[modules/vision jar]
    RootPom --> EngineJar[modules/automation jar]
    RootPom --> TasksJar[modules/tasks jar]
    RootPom --> WatcherJar[modules/watcher shaded jar]
    RootPom --> UpdateJar[modules/update jar]
    RootPom --> AppJar[modules/desktop executable jar]

    ApiJar --> AppBundle[PR-test bundle zip]
    DataJar --> AppBundle
    VisionJar --> AppBundle
    EngineJar --> AppBundle
    TasksJar --> AppBundle
    WatcherJar --> AppBundle
    UpdateJar --> AppBundle
    AppJar --> AppBundle

    Tools[tools/adb and tools/tesseract] --> AppBundle
    Templates[modules/vision templates] --> AppBundle
    CustomTasks[examples/custom-tasks examples] --> AppBundle
```

`modules/desktop` builds the Java application artifact. It is run from source
with `./mvnw javafx:run`; its versioned JAR is not a standalone distribution.
`packaging/desktop` consumes that artifact and the watcher artifact:

- executable jar: `modules/desktop/target/frostguard-desktop-<version>.jar`
- portable PR-test zip: `packaging/desktop/target/frostguard-<version>-desktop-bundle.zip`
- packaging inputs staged under `packaging/desktop/target/input`
- Windows application images: `packaging/desktop/target/app-image/Frostguard`
  and `app-image/Frostguard Nightly`
- Windows installers: versioned MSI packages under
  `packaging/desktop/target/installers/<channel>`
- ADB/Tesseract files staged from `tools/`
- custom task examples staged from root `examples/custom-tasks/`
- template PNGs staged from `modules/vision/src/main/resources/templates`

The native Windows image contains the desktop and watcher launchers plus a
`jlink` runtime. Each launcher receives its Stable or Nightly channel and
workspace contract through packaged JVM options. The watcher and Task Scheduler launch
the native executables when those packaged launcher paths are present, with
the Java/JAR paths retained only for source and temporary PR-test bundles.
Native packaging is opt-in through Maven profiles so the normal reactor build
stays platform-neutral.

The Nightly MSI product version remains monotonic for Windows Installer. Until
Authenticode signing is enabled, both channels reuse the unchanged, accepted
Nightly bootstrap launcher bytes so Smart App Control reputation stays stable
across Java-only updates. Stable behavior still comes from its separate
packaged JVM configuration; only the PE bootstrap metadata retains the Nightly
product name. The application reports its release version from packaged build
metadata, not from the bootstrap file version. A bootstrap, icon, or JDK change
still requires a new launcher identity and must pass the Windows
signing/reputation gate.

The watcher launcher is channel-specific internal infrastructure and does not
receive Start-menu or desktop shortcuts. The installer exposes only the desktop
launcher, optionally creates its desktop shortcut, and can launch it from the
completion page. Installer maintenance refuses to proceed while that channel's
desktop process is running; its background watcher can be stopped independently
without affecting the other channel.

Stable and Nightly use distinct application IDs, upgrade UUIDs, install
directories, shortcuts, update feeds, workspace paths, and workspace-scoped
Java preferences. A first Nightly launch may copy a closed Stable workspace as
a one-time snapshot before persistence opens. Live sharing, continuous sync,
and automatic Nightly-to-Stable migration are not supported.

The installed desktop exposes update controls only for eligible Stable or
Nightly builds. A selected installer is downloaded to
`<workspace>/cache/updates/<channel>/<version>`, verified, and passed to a
detached on-disk `.cmd` waiter launched through `cmd.exe`. The waiter must not
use PowerShell `-EncodedCommand` / `-ExecutionPolicy Bypass` payloads: that
command-line pattern trips Norton Behavioral Protection (`IDP.HELU.PSE96%s_cmd`)
even when Frostguard itself is file-exempted. Windows releases publish the MSI
package directly; the jpackage EXE bootstrap wrapper is not part of the update
contract. The waiter requires a one-time authorization token and waits for the
Frostguard PID to disappear, using a non-interactive delay, before invoking `msiexec` for the same published MSI
in passive, no-restart mode. It pins `INSTALLDIR` to the running launcher's
parent so upgrades retain a user-selected installation directory.
Frostguard authorizes the staged waiter, stops queues and workspace-owned
services, closes SQLite and the workspace lock, and exits. A failed shutdown
cancels the authorization, and the waiter cannot start the installer while the
Frostguard PID is alive. After a successful Windows Installer exit, the waiter
restarts the channel launcher with the same workspace environment. Installer
failure relies on MSI rollback, relaunches the retained application when
possible, and presents the failure instead of reporting success. Manually
downloaded installers remain interactive. Frostguard never replaces its own
running files.

The release feed is a signed envelope whose Ed25519 signature covers the exact
manifest bytes. The embedded project public key is the primary update trust
root. The manifest then binds the immutable installer URL, filename, size, and
SHA-256. Authenticode is an additional check when a release build embeds a
publisher identity; it is not required for project-signed releases.

`modules/watcher` builds a separate shaded watcher jar.

## Where To Change Things

- Add a new task: `modules/api` enum/config if needed, `modules/tasks` routine, `TaskRegistrations`.
- Change scheduling behavior: `ScheduleService`, `TaskDispatcher`, or `TaskQueue`.
- Change a reusable game interaction: `modules/automation/helper`.
- Change OCR/template matching internals: `modules/vision`.
- Add or rename a template: resource under `modules/vision/src/main/resources/templates`, mapping in `templates.properties`, enum in `TemplatesEnum`.
- Change persisted config/profile/task state: `modules/persistence` entities/repositories and engine services.
- Change UI controls or panels: `modules/desktop/src/main/java/dev/frostguard/app/panel/*` plus matching FXML/CSS.
- Change runtime packaging: `packaging/desktop/pom.xml` or its platform sources.
- Change update manifests, selection, download, or trust policy: `modules/update`.
