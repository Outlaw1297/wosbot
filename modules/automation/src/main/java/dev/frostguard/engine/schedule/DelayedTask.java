package dev.frostguard.engine.schedule;

import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import dev.frostguard.data.repository.ProfileRepository;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpMessageSeverityEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.engine.calibration.FrameEpochGuard;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.error.HomeNotFoundException;
import dev.frostguard.vision.logging.ProfileContextLogger;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.JobExecutionOutcome;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.diagnostics.DebugBreakSettings;
import dev.frostguard.engine.diagnostics.WarningSnapshotSettings;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.input.TapJitterPolicy;
import dev.frostguard.engine.service.LoggingService;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.ScheduleService;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.engine.service.StaminaService;
import dev.frostguard.engine.service.BotOcrEngine;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.helper.*;
import dev.frostguard.engine.error.StopExecutionException;
import dev.frostguard.engine.error.TaskPreemptedException;
import dev.frostguard.engine.schedule.preempt.PreemptionToken;
import dev.frostguard.engine.schedule.inject.InjectionRule;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Delayed;
import java.util.concurrent.TimeUnit;

// Foundation class for all game automation tasks. Provides scheduling
// primitives, profile lifecycle, helper wiring, screen-state validation,
// emulator shortcuts, and cooperative preemption/injection.
public abstract class DelayedTask implements Runnable, Delayed, StaminaWaitScheduler {

    // ── core fields ─────────────────────────────────────────────────
    protected volatile boolean recurring = true;
    protected LocalDateTime lastExecutionTime;
    protected LocalDateTime scheduledTime;
    protected String taskName;
    protected AccountDescriptor profile;
    protected String EMULATOR_NUMBER;
    protected TpDailyTaskEnum tpTask;
    protected boolean shouldUpdateConfig;
    protected boolean isInjecting = false;
    private Integer customPriority = null;
    private int repeatIntervalMinutes = 0;
    private String customTaskIdentifier;
    private volatile StaminaDeferral staminaDeferral;

    // ── services ────────────────────────────────────────────────────
    protected EmulatorController emuManager = EmulatorController.getInstance();
    private TapInteractionService tapService;
    protected ScheduleService scheduleService = ScheduleService.obtain();
    protected LoggingService loggingService = LoggingService.obtain();
    private ProfileContextLogger logger;
    protected int currentOcrFailures = 0;
    private volatile boolean debugBreakHeld;
    private final TaskRunWarnings runWarnings = new TaskRunWarnings();

    // ── OCR providers ───────────────────────────────────────────────
    protected BotOcrEngine provider;
    protected ResilientOcrExecutor<Integer> integerHelper;
    protected ResilientOcrExecutor<Duration> durationHelper;
    protected ResilientOcrExecutor<String> stringHelper;

    // ── game helpers ────────────────────────────────────────────────
    protected NavigationHelper navigationHelper;
    protected TemplateSearchHelper templateSearchHelper;
    protected StaminaHelper staminaHelper;
    protected MarchHelper marchHelper;
    protected DeploymentHelper deploymentHelper;
    protected IntelScreenHelper intelScreenHelper;
    protected AllianceHelper allianceHelper;
    protected EventHelper eventHelper;

    // ── formatters ──────────────────────────────────────────────────
    protected static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("HH:mm");
    protected static final DateTimeFormatter DATETIME_FORMATTER = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

    // Changed by pernerch | Date: 2026-07-02 | Why: force stamina OCR refresh after
    // emulator-local profile switches so stale stamina values cannot leak between accounts.
    private static final Map<String, Long> LAST_ACTIVE_PROFILE_BY_EMULATOR = new ConcurrentHashMap<>();

    // ── preemption ──────────────────────────────────────────────────
    private PreemptionToken preemptionToken;

    // ── construction ────────────────────────────────────────────────

    public DelayedTask(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        this.profile = profile;
        this.taskName = tpTask.getName();
        this.scheduledTime = LocalDateTime.now();
        this.EMULATOR_NUMBER = profile.getEmulatorNumber();
        this.tpTask = tpTask;
        this.logger = new ProfileContextLogger(this.getClass(), profile);

        // wire OCR + helpers in a single pass
        this.provider = new BotOcrEngine(emuManager, EMULATOR_NUMBER);
        this.integerHelper = new ResilientOcrExecutor<>(provider);
        this.durationHelper = new ResilientOcrExecutor<>(provider);
        this.stringHelper = new ResilientOcrExecutor<>(provider);

        this.templateSearchHelper = new TemplateSearchHelper(emuManager, EMULATOR_NUMBER, profile);
        this.templateSearchHelper.setPreemptionCheck(this::checkPreemption);
        this.navigationHelper = new NavigationHelper(emuManager, EMULATOR_NUMBER, profile);
        this.marchHelper = new MarchHelper(emuManager, EMULATOR_NUMBER, stringHelper, profile);
        this.deploymentHelper = new DeploymentHelper(emuManager, EMULATOR_NUMBER, templateSearchHelper,
                integerHelper, durationHelper, profile);
        this.staminaHelper = new StaminaHelper(emuManager, EMULATOR_NUMBER, integerHelper,
                profile, marchHelper);
        this.intelScreenHelper = new IntelScreenHelper(emuManager, EMULATOR_NUMBER,
                templateSearchHelper, navigationHelper, profile);
        this.allianceHelper = new AllianceHelper(emuManager, EMULATOR_NUMBER,
                templateSearchHelper, navigationHelper, profile);
        this.eventHelper = new EventHelper(emuManager, EMULATOR_NUMBER, profile);
        this.tapService = TapInteractionService.forController(emuManager, EMULATOR_NUMBER, this::checkPreemption);
    }

    // ── abstract / hook methods ─────────────────────────────────────

    protected abstract void execute();

    protected LaunchPoint getRequiredStartLocation() { return LaunchPoint.ANY; }

    public boolean provideDailyMissionProgress() { return false; }

    public boolean provideTriumphProgress() { return false; }

    protected boolean consumesStamina() { return false; }

    protected boolean acceptsInjections() { return true; }

    protected Object getDistinctKey() {
        return customTaskIdentifier;
    }

    // ── main entry point ────────────────────────────────────────────

    @Override
    public void run() {
        checkPreemption();
        staminaDeferral = null;
        refreshProfileFromDb();
        checkPreemption();
        Map<String, String> configBeforeExecution = snapshotProfileConfig();
        boolean switchedProfileOnEmulator = markAndDetectProfileSwitchFlow();
        if (switchedProfileOnEmulator) {
            // Changed by pernerch | Date: 2026-07-02 | Why: publish active-profile changes
            // so UI title/profile context tracks the account currently controlling the emulator.
            scheduleService.notifyActiveProfile(profile.getId());
        }
        long t0 = System.currentTimeMillis();
        int baselineOcr = this.currentOcrFailures;
        int baselineTemplate = this.templateSearchHelper.getFailedSearches();
        JobExecutionOutcome outcome = JobExecutionOutcome.NEUTRAL;

        try (SettledFrameScope ignored = SettledFrameScope.open(emuManager, EMULATOR_NUMBER)) {
            try {
                // lifecycle tasks skip validation entirely
                if (tpTask == TpDailyTaskEnum.INITIALIZE
                        || tpTask == TpDailyTaskEnum.SKIP_TUTORIAL
                        || tpTask == TpDailyTaskEnum.CREATE_CHARACTER) {
                    execute();
                    outcome = JobExecutionOutcome.SUCCESS;
                    return;
                }

                verifyGameProcessActive();
                navigationHelper.ensureCorrectScreenLocation(getRequiredStartLocation());

                if (switchedProfileOnEmulator) {
                    // Changed by pernerch | Date: 2026-07-02 | Why: refresh stamina immediately on
                    // profile handover so downstream task logic always starts from current account data.
                    logInfo("Profile switch detected on emulator " + EMULATOR_NUMBER + ". Refreshing stamina from HUD.");
                    staminaHelper.updateStaminaFromHud();
                }

                if (consumesStamina() && StaminaService.getServices().requiresUpdate(profile.getId())) {
                    staminaHelper.updateStaminaFromHud();
                }

                execute();

                if (shouldUpdateConfig) {
                    persistChangedProfileSettings(configBeforeExecution);
                }

                sleepTask(2000);
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
                outcome = JobExecutionOutcome.SUCCESS;
            } catch (TaskPreemptedException preempted) {
                outcome = JobExecutionOutcome.NEUTRAL;
                throw preempted;
            } catch (RuntimeException failure) {
                outcome = JobExecutionOutcome.FAILURE;
                throw failure;
            }
        } finally {
            long elapsed = System.currentTimeMillis() - t0;
            int ocrDelta = this.currentOcrFailures - baselineOcr;
            int templateDelta = this.templateSearchHelper.getFailedSearches() - baselineTemplate;
            StatisticsService.obtain()
                    .logJobExecution(profile, taskName, elapsed, ocrDelta, templateDelta, outcome);
        }
    }

    private void refreshProfileFromDb() {
        if (profile == null || profile.getId() == null) return;
        try {
            AccountDescriptor fresh = ProfileRepository.getRepository()
                    .getAccountWithSettingsById(profile.getId());
            if (fresh != null) this.profile = fresh;
        } catch (Exception ex) {
            logWarning("Profile refresh failed before execution: " + ex.getMessage());
        }
    }

    private Map<String, String> snapshotProfileConfig() {
        Map<String, String> snapshot = new LinkedHashMap<>();
        if (profile == null || profile.getConfigs() == null) return snapshot;
        profile.getConfigs().forEach(setting ->
                snapshot.put(setting.getConfigurationName(), setting.getValue()));
        return snapshot;
    }

    private void persistChangedProfileSettings(Map<String, String> before) {
        shouldUpdateConfig = false;
        for (var change : changedProfileSettings(before, profile).entrySet()) {
            if (!ConfigService.obtain().writeAccountSetting(profile, change.getKey(), change.getValue())) {
                logWarning("Profile config write failed for " + change.getKey().name());
            }
        }
    }

    static Map<ConfigurationKeyEnum, String> changedProfileSettings(
            Map<String, String> before, AccountDescriptor after) {
        Map<ConfigurationKeyEnum, String> changed = new EnumMap<>(ConfigurationKeyEnum.class);
        if (after == null || after.getConfigs() == null) return changed;
        for (var setting : after.getConfigs()) {
            if (Objects.equals(before.get(setting.getConfigurationName()), setting.getValue())) continue;
            try {
                changed.put(ConfigurationKeyEnum.valueOf(setting.getConfigurationName()), setting.getValue());
            } catch (IllegalArgumentException ignored) {
                // Unknown persisted keys cannot be routed through the typed configuration writer.
            }
        }
        return changed;
    }

    // Changed by pernerch | Date: 2026-07-02 | Why: detect emulator-local profile handover
    // so runtime state (stamina + active profile context) is refreshed exactly once per switch.
    private boolean markAndDetectProfileSwitchFlow() {
        if (EMULATOR_NUMBER == null || EMULATOR_NUMBER.isBlank() || profile == null || profile.getId() == null) {
            return false;
        }

        Long previousProfileId = LAST_ACTIVE_PROFILE_BY_EMULATOR.put(EMULATOR_NUMBER, profile.getId());
        return previousProfileId != null && !previousProfileId.equals(profile.getId());
    }

    private boolean deferForBearTrapProtection(BearTrapProtectionPolicy.Decision decision) {
        if (!decision.blocked()) {
            return false;
        }

        LocalDateTime retryAt = LocalDateTime.ofInstant(decision.releaseAt(), ZoneId.systemDefault());
        reschedule(retryAt);
        String reason = decision.reason() == BearTrapProtectionPolicy.BlockReason.ALL_TASKS
                ? "all scheduled tasks are paused"
                : "this task can start a rally";
        logInfo("Bear Trap " + decision.trapNumbers() + " protection window is active and " + reason
                + ". Rescheduling " + taskName + " for " + retryAt.format(DATETIME_FORMATTER));
        return true;
    }

    /**
     * Rechecks the protection window immediately before a rally-producing tap.
     * This closes the gap where a task began before the window but reached its
     * rally screen after protection had started.
     */
    protected boolean deferIfBearTrapBlocksRallyStart() {
        return deferForBearTrapProtection(BearTrapProtectionPolicy.evaluateRallyStart(profile));
    }

    private void verifyGameProcessActive() {
        if (!emuManager.isPackageRunning(EMULATOR_NUMBER, EmulatorController.GAME.getPackageName())) {
            throw new HomeNotFoundException("Game process is not active");
        }
    }

    // ── OCR convenience ─────────────────────────────────────────────

    protected Integer readNumberValue(PointData tl, PointData br, OcrSettingsData cfg) {
        Integer val = integerHelper.attemptRecognition(tl, br, 5, 200L, cfg,
                text -> RegexNumberParser.conformsTo(text, CommonOCRSettings.NUMBER_PATTERN),
                text -> RegexNumberParser.extractByPattern(text, CommonOCRSettings.NUMBER_PATTERN));
        logDebug("Number OCR result: " + (val != null ? val : "null"));
        return val;
    }

    protected String readStringValue(PointData tl, PointData br, OcrSettingsData cfg) {
        String val = stringHelper.attemptRecognition(tl, br, 5, 200L, cfg,
                Objects::nonNull, text -> text);
        logDebug("String OCR result: " + (val != null ? val : "null"));
        return val;
    }

    // ── emulator interaction ────────────────────────────────────────

    // All tap input funnels through TapInteractionService so randomization,
    // preemption checks, clamping, and repeated-tap timing stay consistent.

    /**
     * Taps a randomized coordinate inside the actual matched bounding region
     * of a template-search result. Prefer this over tapping the raw match
     * center; it is a no-op returning {@code false} for misses.
     */
    public boolean tapInside(ImageSearchResultData result) {
        return tapService.tapInside(result);
    }

    /** Repeated variant of {@link #tapInside(ImageSearchResultData)}. */
    public boolean tapInside(ImageSearchResultData result, int count, int delayMs) {
        return tapService.tapInside(result, count, delayMs);
    }

    /** Taps a randomized coordinate inside a known safe UI area. */
    public void tapInside(AreaData area) {
        tapService.tapInside(area);
    }

    /** Repeated variant of {@link #tapInside(AreaData)}. */
    public void tapInside(AreaData area, int count, int delayMs) {
        tapService.tapInside(area, count, delayMs);
    }

    /**
     * Taps within the default jitter radius
     * ({@link TapJitterPolicy#DEFAULT_POINT_JITTER_RADIUS} px) of the given
     * point. Standard replacement for legacy fixed-coordinate taps; prefer
     * {@link #tapInside(AreaData)} whenever a safe area is known.
     */
    public void tapNear(PointData point) {
        tapService.tapNear(point);
    }

    /**
     * Precision tap with explicitly bounded jitter. Use for small controls
     * or minigame interactions where a large area is not safe.
     */
    public void tapNear(PointData point, int radius) {
        tapService.tapNear(point, radius);
    }

    /** Repeated variant of {@link #tapNear(PointData, int)}. */
    public void tapNear(PointData point, int radius, int count, int delayMs) {
        tapService.tapNear(point, radius, count, delayMs);
    }

    /**
     * Taps a randomized coordinate inside the rectangle bounded by two
     * diagonal corners. Convenience overload of {@link #tapInside(AreaData)};
     * degenerate rectangles (both corners equal) receive bounded jitter
     * instead of a fixed tap.
     */
    public void tapInside(PointData corner1, PointData corner2) {
        tapService.tapInside(new AreaData(corner1, corner2));
    }

    /**
     * Repeated variant of {@link #tapInside(PointData, PointData)}; performs
     * exactly {@code count} taps ({@code count <= 0} taps nothing),
     * re-samples every coordinate, and applies the delay after every tap
     * including the last.
     */
    public void tapInside(PointData corner1, PointData corner2, int count, int delayMs) {
        tapService.tapInside(new AreaData(corner1, corner2), count, delayMs);
    }

    public void swipe(PointData start, PointData end) {
        checkPreemption();
        emuManager.swipeScreen(EMULATOR_NUMBER, start, end);
    }

    public void swipe(PointData start, PointData end, int durationMs) {
        checkPreemption();
        emuManager.swipeScreen(EMULATOR_NUMBER, start, end, durationMs);
    }

    public void pressBack() {
        checkPreemption();
        emuManager.pressBack(EMULATOR_NUMBER);
        // Back on a bare Home/World screen raises "Quit game?"; Cancel it before the next action.
        if (navigationHelper != null) {
            navigationHelper.dismissQuitGameDialogIfPresent();
        }
    }

    // ── interruptible sleep with injection ───────────────────────────

    private static final long INJECTION_INPUT_SETTLE_MS = 1_500L;

    protected void sleepTask(long millis) {
        checkPreemption();
        if (millis > 0L) {
            // UI may change during settle; do not reuse a pinned frame across the wait.
            dev.frostguard.engine.helper.SettledFrameScope.invalidateCurrent();
        }
        long deadline = System.currentTimeMillis() + millis;
        try {
            while (true) {
                long left = deadline - System.currentTimeMillis();
                if (left <= 0) break;

                // Right after an input the old screen can still be visible, so an injected
                // tap would land on the screen that is opening.
                if (!isInjecting && acceptsInjections()
                        && FrameEpochGuard.isInputSettled(EMULATOR_NUMBER, INJECTION_INPUT_SETTLE_MS)
                        && !BearTrapProtectionPolicy.isFullPauseActive(profile)) {
                    InjectionRule pending = GlobalMonitorService.getInstance()
                            .pollPendingInjection(profile.getId());
                    if (pending != null) {
                        isInjecting = true;
                        try {
                            logDebug("Injecting: " + pending.getRuleName());
                            pending.executeInjection(emuManager, profile, this);
                            logDebug("Injection done: " + pending.getRuleName());
                        } catch (Exception ex) {
                            logError("Injection error: " + pending.getRuleName(), ex);
                        } finally {
                            isInjecting = false;
                        }
                    }
                }

                Thread.sleep(Math.min(left, 200));
                checkPreemption();
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            throw new RuntimeException("Task interrupted during sleep", ie);
        }
    }

    // ── preemption ──────────────────────────────────────────────────

    public void attachToken(PreemptionToken token) { this.preemptionToken = token; }

    protected void checkPreemption() {
        if (debugBreakHeld) {
            throw StopExecutionException.withReason(
                    StopExecutionException.Reason.USER_CANCELLED,
                    "Debug break is holding this task");
        }
        if (Thread.currentThread().isInterrupted()) {
            throw new StopExecutionException("Task interrupted by user request");
        }
        if (preemptionToken != null) preemptionToken.check();
        BearTrapTurns.requireTurn(profile, tpTask);
    }

    // ── logging ─────────────────────────────────────────────────────
    // Changed by pernerch | Date: 2026-07-02 | Why: Ensure consistent profile name in logs for multi-profile 
    // emulator debugging. All log levels now include profile name for clarity when multiple profiles 
    // execute tasks on the same emulator (critical for detecting profile-switch race conditions).

    public void logInfo(String message) {
        // Changed: Include profile name in INFO logs for consistency across all log levels.
        // This is critical for multi-profile debugging where multiple TaskQueues run concurrently.
        logger.info(profile.getName() + " - " + message);
        loggingService.emit(TpMessageSeverityEnum.INFO, taskName, profile.getName(), message);
    }

    public void logWarning(String message) {
        reportWarning(message, true);
    }

    /**
     * A warning the routine will retry on its own. The queue stays running so a
     * screen that is still settling can be recognized on the next check.
     */
    public void logRetryableWarning(String message) {
        reportWarning(message, false);
    }

    /** Warnings and errors logged since the queue started the current run. */
    TaskRunWarnings runWarnings() {
        return runWarnings;
    }

    private void reportWarning(String message, boolean pauseQueue) {
        runWarnings.record(message);
        String line = pinpoint(message);
        String snapshot = pauseQueue ? prepareDebugBreakSnapshot("warning", message) : "";
        if (!snapshot.isBlank()) {
            line = line + " " + snapshot;
        }
        logger.warn(profile.getName() + " - " + line);
        loggingService.emit(TpMessageSeverityEnum.WARNING, taskName, profile.getName(), line);
        incrementOcrFailureIfRelevant(message);
        if (pauseQueue) {
            holdAfterFailure("warning", line, snapshot);
        }
    }

    public void logError(String message) {
        runWarnings.record(message);
        String line = pinpoint(message);
        String snapshot = prepareDebugBreakSnapshot("error", message);
        if (!snapshot.isBlank()) {
            line = line + " " + snapshot;
        }
        logger.error(profile.getName() + " - " + line);
        loggingService.emit(TpMessageSeverityEnum.ERROR, taskName, profile.getName(), line);
        incrementOcrFailureIfRelevant(message);
        holdAfterFailure("error", line, snapshot);
    }

    public void logError(String message, Throwable t) {
        runWarnings.record(message);
        String line = pinpoint(message);
        String snapshot = prepareDebugBreakSnapshot("error", message);
        if (!snapshot.isBlank()) {
            line = line + " " + snapshot;
        }
        logger.error(profile.getName() + " - " + line, t);
        loggingService.emit(TpMessageSeverityEnum.ERROR, taskName, profile.getName(), line);
        incrementOcrFailureIfRelevant(message);
        holdAfterFailure("error", line, snapshot);
    }

    private String pinpoint(String message) {
        String name = taskName == null || taskName.isBlank() ? "unknown" : taskName;
        return "task=" + name + " | " + (message == null ? "" : message);
    }

    /**
     * Captures one diagnostic frame before the failure line is emitted when either
     * Pause-on-warnings or Snapshot-on-warnings is enabled, so the ERROR/WARN console
     * row already carries a clickable {@code snapshot=} token.
     */
    private String prepareDebugBreakSnapshot(String level, String message) {
        if (message != null && message.contains("snapshot=")) {
            return "";
        }
        boolean debugBreak = !debugBreakHeld && DebugBreakSettings.enabled();
        boolean warningSnapshot = WarningSnapshotSettings.enabled();
        if (!debugBreak && !warningSnapshot) {
            return "";
        }
        return captureDebugBreakFrame(debugBreak ? "debugbreak" : "warnings", level);
    }

    /**
     * Stops further taps after the first warning or error and pauses the queue.
     * The emulator stays on that screen until the operator resumes. A later
     * preemption check repeats the stop when a routine catches the first one.
     */
    private void holdAfterFailure(String level, String line, String snapshot) {
        if (debugBreakHeld || !DebugBreakSettings.enabled()) {
            return;
        }
        debugBreakHeld = true;
        String evidence = snapshot == null || snapshot.isBlank()
                ? captureDebugBreakFrame("debugbreak", level)
                : snapshot;
        logInfo("DEBUG BREAK: queue paused after " + level + ". Screen left on the failure. "
                + line + (evidence.isBlank() || line.contains(evidence) ? "" : " " + evidence));
        pauseQueueForDebugBreak();
        throw StopExecutionException.withReason(
                StopExecutionException.Reason.USER_CANCELLED,
                "Debug break after " + level);
    }

    private String captureDebugBreakFrame(String activity, String level) {
        try {
            if (emuManager == null || EMULATOR_NUMBER == null) {
                return "snapshot=unavailable; reason=no-emulator";
            }
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            if (frame == null) {
                return "snapshot=unavailable; reason=no-frame";
            }
            return new DiagnosticSnapshotStore(WorkspacePaths.current().root())
                    .write(frame, activity, profile, level, Instant.now())
                    .map(path -> "snapshot=" + path)
                    .orElse("snapshot=unavailable; reason=write-failed");
        } catch (RuntimeException failure) {
            return "snapshot=unavailable; reason=" + failure.getClass().getSimpleName();
        }
    }

    private void pauseQueueForDebugBreak() {
        try {
            if (profile == null || profile.getId() == null || scheduleService == null) {
                logInfo("DEBUG BREAK: queue was not paused because the profile queue is unknown.");
                return;
            }
            TaskQueue queue = scheduleService.getCoordinator().getQueue(profile.getId());
            if (queue == null) {
                logInfo("DEBUG BREAK: queue was not paused because no queue is registered.");
                return;
            }
            queue.pause();
        } catch (RuntimeException failure) {
            logInfo("DEBUG BREAK: queue pause failed: " + failure.getClass().getSimpleName());
        }
    }

    public void logDebug(String message) {
        logger.debug(profile.getName() + " - " + message);
        loggingService.emit(TpMessageSeverityEnum.DEBUG, taskName, profile.getName(), message);
    }

    private void incrementOcrFailureIfRelevant(String message) {
        if (message != null && message.toLowerCase().contains("ocr")) {
            this.currentOcrFailures++;
        }
    }

    // ── scheduling ──────────────────────────────────────────────────

    public void reschedule(LocalDateTime rescheduledTime) {
        scheduledTime = Objects.requireNonNull(rescheduledTime);
    }

    public void clearSchedule() {
        scheduledTime = null;
    }

    @Override
    public void deferForStamina(
            int minimumRequired,
            int regenerationTarget,
            LocalDateTime retryAt,
            LocalDateTime earliestRunnableAt) {
        staminaDeferral = new StaminaDeferral(minimumRequired, regenerationTarget, earliestRunnableAt);
        reschedule(retryAt);
    }

    public StaminaDeferral getStaminaDeferral() {
        return staminaDeferral;
    }

    public void restoreStaminaDeferral(StaminaDeferral deferral) {
        staminaDeferral = deferral;
    }

    public void clearStaminaDeferral() {
        staminaDeferral = null;
    }

    @Override
    public long getDelay(TimeUnit unit) {
        if (scheduledTime == null) {
            return Long.MAX_VALUE;
        }
        return delayInUnits(Duration.between(LocalDateTime.now(), scheduledTime), unit);
    }

    static long delayInUnits(Duration remaining, TimeUnit unit) {
        long delay = unit.convert(remaining);
        return delay == 0 && !remaining.isNegative() && !remaining.isZero() ? 1 : delay;
    }

    @Override
    public int compareTo(Delayed o) {
        if (this == o) return 0;
        if (o instanceof DelayedTask other) {
            if (this.scheduledTime == null && other.scheduledTime == null) return 0;
            if (this.scheduledTime == null) return 1;
            if (other.scheduledTime == null) return -1;
            return this.scheduledTime.compareTo(other.scheduledTime);
        }
        return Long.compare(this.getDelay(TimeUnit.MILLISECONDS), o.getDelay(TimeUnit.MILLISECONDS));
    }

    // ── getters & setters ───────────────────────────────────────────

    public boolean isRecurring() { return recurring; }
    public void setRecurring(boolean recurring) { this.recurring = recurring; }
    public LocalDateTime getLastExecutionTime() { return lastExecutionTime; }
    public void setLastExecutionTime(LocalDateTime t) { this.lastExecutionTime = t; }
    public Integer getTpDailyTaskId() { return tpTask.getId(); }
    public TpDailyTaskEnum getTpTask() { return tpTask; }
    public String getTaskName() { return taskName; }
    public void setTaskName(String taskName) { this.taskName = taskName; }
    public Integer getCustomPriority() { return customPriority; }
    public void setCustomPriority(Integer p) { this.customPriority = p; }
    public int getRepeatIntervalMinutes() { return repeatIntervalMinutes; }
    public void setRepeatIntervalMinutes(int m) { this.repeatIntervalMinutes = m; }
    public void setProfile(AccountDescriptor profile) { this.profile = profile; }
    public LocalDateTime getScheduled() { return scheduledTime; }
    public AccountDescriptor getProfile() { return profile; }
    public void setShouldUpdateConfig(boolean v) { this.shouldUpdateConfig = v; }
    protected boolean writeProfileSetting(ConfigurationKeyEnum key, Object value) {
        return ConfigService.obtain().writeAccountSetting(profile, key, value == null ? "" : value.toString());
    }
    public void setCustomTaskIdentifier(String id) { this.customTaskIdentifier = id; }

    // ── equality & hashing ──────────────────────────────────────────

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof DelayedTask that)) return false;
        if (getClass() != that.getClass()) return false;
        if (tpTask != that.tpTask) return false;
        if (!Objects.equals(profile.getId(), that.profile.getId())) return false;

        Object k1 = this.getDistinctKey();
        Object k2 = that.getDistinctKey();
        if (k1 == null && k2 == null) return true;
        return Objects.equals(k1, k2);
    }

    @Override
    public int hashCode() {
        Object key = getDistinctKey();
        if (key == null) return Objects.hash(getClass(), tpTask, profile.getId());
        return Objects.hash(getClass(), tpTask, profile.getId(), key);
    }
}
