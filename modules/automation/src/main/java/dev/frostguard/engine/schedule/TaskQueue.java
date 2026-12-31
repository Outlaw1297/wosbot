package dev.frostguard.engine.schedule;

import dev.frostguard.api.runtime.WorkspacePaths;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.PriorityBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.IdleBehaviorEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.configs.TpMessageSeverityEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ActionRequiredIncidentReport;
import dev.frostguard.api.domain.TaskFailureReport;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.ProfileStatusData;
import dev.frostguard.api.domain.TaskQueueStatusData;
import dev.frostguard.api.domain.TaskRunOutcome;
import dev.frostguard.api.domain.TaskRunRecordData;
import dev.frostguard.api.domain.TaskStateData;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.emulator.EmulatorSlotFairness;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.emulator.QueuePositionListener;
import dev.frostguard.engine.error.ADBConnectionException;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.HomeNotFoundException;
import dev.frostguard.engine.error.LoggedInElsewhereException;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.error.ProfileInReconnectStateException;
import dev.frostguard.engine.error.QuitDialogStuckException;
import dev.frostguard.engine.error.StopExecutionException;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.schedule.inject.InjectionRule;
import dev.frostguard.engine.schedule.preempt.PreemptionRule;
import dev.frostguard.engine.schedule.priority.DefaultTaskPriorityProvider;
import dev.frostguard.engine.schedule.priority.TaskPriorityProvider;
import dev.frostguard.engine.service.AnalyticsService;
import dev.frostguard.engine.service.ActionRequiredIncidentService;
import dev.frostguard.engine.service.TaskFailureIncidentService;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.LoggingService;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;
import dev.frostguard.engine.service.TaskManagementService;
import dev.frostguard.engine.service.TaskRunHistoryService;
import dev.frostguard.vision.convert.GameTimeUtils;

/**
 * Per-profile task execution engine.  Runs on a virtual thread and
 * continuously dequeues the highest-priority ready task, dispatching
 * it against the bound Android device.
 */
public class TaskQueue {

    private static final Logger logger = LoggerFactory.getLogger(TaskQueue.class);
    private static final String APP_LAUNCHER_PROPERTY = "frostguard.launcher";
    private static final long   TICK_INTERVAL_MS = 999L;
    private static final Duration BEAR_TRAP_RETRY_GRACE = Duration.ofSeconds(30);
    private static final long TRAP_CHOICE_CHECK_MS = 10_000L;
    protected static final DateTimeFormatter TS_FMT =
            DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm:ss");

    private final TaskPriorityProvider rankingStrategy = new DefaultTaskPriorityProvider();
    private final PriorityBlockingQueue<DelayedTask> taskBacklog =
            new PriorityBlockingQueue<>(11, Comparator.comparing(
                    DelayedTask::getScheduled,
                    Comparator.nullsLast(Comparator.naturalOrder())));

    private static final long UNOWNED_EMULATOR_SWEEP_MS = 30_000L;
    private static final UnownedEmulatorWatch UNOWNED_EMULATORS = new UnownedEmulatorWatch();
    private static final AtomicLong lastUnownedSweepMs = new AtomicLong();

    protected final EmulatorController deviceBridge = EmulatorController.getInstance();
    private boolean keepingDeviceForOwnTask;
    /** Signed in without due work while tasks gather on the other accounts. */
    private volatile boolean keepingDeviceWhileTasksGather;
    private static final long SWITCH_WAIT_RELOAD_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static volatile LoadedSwitchWait loadedSwitchWait;
    /** Tasks an operator started, with the time they were set to. They never wait. Guarded by this. */
    private final Map<DelayedTask, LocalDateTime> startedByOperator = new IdentityHashMap<>();

    final TaskQueueStatusData statusModel = new TaskQueueStatusData();
    private final TaskQueueExecutor executor = new TaskQueueExecutor();
    private volatile Clock activeHoursClock = Clock.systemDefaultZone();
    /** Tasks parked at an active-hours opening, with the schedule they return to. Guarded by this. */
    private final Map<DelayedTask, ActiveHoursHold> activeHoursHolds = new IdentityHashMap<>();
    private volatile AccountDescriptor profile;
    private volatile ExecutionContext   runningContext;
    private volatile LocalDateTime      sessionOrigin;
    private volatile String             profileCooldownStatus;
    // Changed by pernerch | Date: 2026-07-04 | Why: ensure first startup cycle runs Initialize regardless of idle heuristics.
    private volatile boolean    forceInitialInitialize = true;
    private volatile boolean    idleWakeInitializationPending = false;
    private volatile boolean    idleWakeInitializationForceNow = false;
    // Set when the lease is released: the emulator was closed or handed to another profile.
    private volatile boolean    startupRequiredAfterRelease = false;
    private volatile boolean    shuttingDown = false;
    private volatile boolean    stoppedCleanly = false;
    private volatile boolean    reportedTurnWait = false;
    private volatile LocalDateTime idleSince;
    private long lastTrapChoiceCheckMs;
    private volatile int        consecutiveTickFailures = 0;
    /** The task taken off the backlog by the current tick, and when, so an error cannot lose it. */
    private DelayedTask         claimedTask;
    private LocalDateTime       claimedAt;
    final QueuedWorkUrgency slotUrgency = new QueuedWorkUrgency(
            () -> profile,
            () -> shuttingDown || isPaused() || outsideActiveHours().isPresent() ? null : profile,
            taskBacklog,
            this::emitInfo);

    public enum StopStatus {
        TERMINATED,
        TIMED_OUT,
        CALLER_INTERRUPTED
    }

    public record StopResult(Long profileId, String profileName, String activeTask,
            StopStatus status, long elapsedMillis) {
        public boolean terminated() {
            return status == StopStatus.TERMINATED;
        }
    }

    public TaskQueue(AccountDescriptor profile) { this.profile = profile; }

    // ---- queue manipulation ------------------------------------------------

    public synchronized void enqueue(DelayedTask task) { taskBacklog.offer(task); }

    public synchronized boolean dequeue(TpDailyTaskEnum kind) {
        DelayedTask ref = DelayedTaskRegistry.create(kind, profile);
        if (ref == null) { emitWarn("Cannot build prototype for removal: " + kind.getName()); return false; }
        boolean hit = taskBacklog.removeIf(t -> t.equals(ref));
        if (hit) emitInfoTask(ref, "Removed " + kind.getName() + " from queue");
        else     emitInfo("Task " + kind.getName() + " not present in queue");
        return hit;
    }

    public synchronized boolean dequeueByKey(String distinctKey) {
        boolean hit = taskBacklog.removeIf(t -> {
            Object k = t.getDistinctKey();
            return k != null && k.toString().equals(distinctKey);
        });
        emitInfo(hit ? "Removed custom task: " + distinctKey : "Custom task not found: " + distinctKey);
        return hit;
    }

    // ---- accessors ---------------------------------------------------------

    public LocalDateTime     getScheduledUntil() { return statusModel.getDelayUntil(); }
    public boolean           isActive()          { return statusModel.isRunning(); }

    /**
     * True when siblings may hand this queue the emulator or wait for its turn. An active queue
     * whose worker has ended, or whose loop keeps failing, would never give the turn back. A
     * paused queue, or one waiting to retry a failed start, cannot use the emulator until its
     * retry time, and a handoff would cut that wait short.
     */
    boolean canTakeTurn() {
        return isActive() && executor.isAlive()
                && !SchedulerFailurePolicy.mustYield(consecutiveTickFailures)
                && !isPaused() && !waitingToRetryStartup();
    }

    private boolean waitingToRetryStartup() {
        return requiresSlotAcquisition(sessionOrigin)
                && idleWakeInitializationPending && !idleWakeInitializationForceNow
                && hasDeferredIdleWakeInitialize();
    }

    /** True while this profile holds the emulator or has work that should start its turn now. */
    boolean passStillOpen() {
        return sessionOrigin != null || isReadyForTurn();
    }

    /** The same for profiles on other emulators, which can use a slot that is only kept while tasks gather. */
    private boolean needsGlobalSlot() {
        return sessionOrigin != null ? !keepingDeviceWhileTasksGather : isReadyForTurn();
    }

    private boolean isReadyForTurn() {
        return isReadyForTurnBy(LocalDateTime.now());
    }

    private boolean isReadyForTurnBy(LocalDateTime time) {
        return turnReadyAt().filter(ready -> !ready.isAfter(time)).isPresent();
    }

    /** When this profile's queued work is reason enough to change accounts, see {@link ProfileSwitchWait}. */
    Optional<LocalDateTime> turnReadyAt() {
        Duration wait = switchWait();
        LocalDateTime reset = nextDailyReset();
        synchronized (this) {
            startedByOperator.entrySet().removeIf(entry -> !entry.getValue().equals(entry.getKey().getScheduled()));
            return taskBacklog.stream()
                    .filter(task -> task.getScheduled() != null)
                    .map(task -> startedByOperator.containsKey(task) ? task.getScheduled()
                            : ProfileSwitchWait.readyAt(task.getTpTask(), task.getScheduled(), wait, reset))
                    .min(Comparator.naturalOrder());
        }
    }

    /** Zero for a profile alone, which has nobody to change to. */
    private Duration switchWait() {
        Duration configured = configuredSwitchWait();
        return configured.isZero() || !anotherEnabledProfile() ? Duration.ZERO : configured;
    }

    /**
     * Every queue asks for the wait of every other queue on each tick, so the setting is kept for a
     * few seconds. Overridable so tests can choose the wait.
     */
    protected Duration configuredSwitchWait() {
        LoadedSwitchWait loaded = loadedSwitchWait;
        if (loaded == null || System.nanoTime() - loaded.loadedAt() > SWITCH_WAIT_RELOAD_NANOS) {
            loaded = new LoadedSwitchWait(ProfileSwitchWait.ofMinutes(
                    Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                            .map(settings -> settings.get(ConfigurationKeyEnum.PROFILE_SWITCH_WAIT_MINUTES_INT.name()))
                            .map(TaskQueue::parseInteger)
                            .orElse(null)), System.nanoTime());
            loadedSwitchWait = loaded;
        }
        return loaded.duration();
    }

    /** Overridable so tests do not depend on the time of day. */
    protected LocalDateTime nextDailyReset() {
        return GameTimeUtils.dailyResetTime();
    }

    private record LoadedSwitchWait(Duration duration, long loadedAt) {
    }

    public boolean           isPaused()          { return statusModel.isPaused(); }
    public AccountDescriptor getProfile()        { return profile; }

    public synchronized void applyProfileUpdate(AccountDescriptor updatedProfile) {
        if (updatedProfile == null || updatedProfile.getId() == null
                || profile == null || !updatedProfile.getId().equals(profile.getId())) return;
        profile = updatedProfile;
        taskBacklog.forEach(task -> task.setProfile(updatedProfile));
    }

    public boolean isExecutingTask(TpDailyTaskEnum kind) {
        ExecutionContext snap = runningContext;
        return snap != null && snap.getTask().getTpTask() == kind;
    }

    public synchronized boolean isTaskQueued(TpDailyTaskEnum kind) {
        DelayedTask ref = DelayedTaskRegistry.create(kind, profile);
        return ref != null && taskBacklog.stream().anyMatch(t -> t.equals(ref));
    }

    public synchronized boolean isTaskQueued(String key) {
        return taskBacklog.stream().anyMatch(t -> {
            Object k = t.getDistinctKey();
            return k != null && k.toString().equals(key);
        });
    }

    public synchronized boolean isTaskScheduledSoon(TpDailyTaskEnum kind, long withinSec) {
        DelayedTask ref = DelayedTaskRegistry.create(kind, profile);
        return ref != null && taskBacklog.stream()
                .filter(t -> t.equals(ref))
                .anyMatch(t -> t.getDelay(TimeUnit.SECONDS) <= withinSec);
    }

    /** When the first queued task of one of these kinds is due. */
    public synchronized Optional<LocalDateTime> getNextScheduledTime(Set<TpDailyTaskEnum> kinds) {
        return taskBacklog.stream()
                .filter(task -> kinds.contains(task.getTpTask()))
                .map(DelayedTask::getScheduled)
                .filter(Objects::nonNull)
                .min(Comparator.naturalOrder());
    }

    /** The queue order, for tests. */
    synchronized List<TpDailyTaskEnum> getNextQueuedTaskTypes(int limit) {
        if (limit <= 0) {
            return List.of();
        }

        Comparator<DelayedTask> priorityOrder = Comparator
                .comparingInt(rankingStrategy::getPriority)
                .reversed();
        Comparator<DelayedTask> queueOrder = Comparator
                .comparing(DelayedTask::getScheduled, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(priorityOrder);
        return taskBacklog.stream()
                .sorted(queueOrder)
                .limit(limit)
                .map(DelayedTask::getTpTask)
                .toList();
    }

    /**
     * One synchronized peek for Telegram/control-API status. Avoids scanning every
     * {@link TpDailyTaskEnum} with per-task queue locks.
     */
    public synchronized FleetTaskPeek peekFleetTasks() {
        TpDailyTaskEnum executing = null;
        ExecutionContext ctx = runningContext;
        if (ctx != null && ctx.getTask() != null) {
            executing = ctx.getTask().getTpTask();
        }
        Comparator<DelayedTask> priorityOrder = Comparator
                .comparingInt(rankingStrategy::getPriority)
                .reversed();
        DelayedTask next = taskBacklog.stream()
                .sorted(Comparator
                        .comparing(DelayedTask::getScheduled, Comparator.nullsLast(Comparator.naturalOrder()))
                        .thenComparing(priorityOrder))
                .findFirst()
                .orElse(null);
        TpDailyTaskEnum nextType = next == null ? null : next.getTpTask();
        LocalDateTime nextAt = next == null ? null : next.getScheduled();
        return new FleetTaskPeek(executing, nextType, nextAt, taskBacklog.size());
    }

    public record FleetTaskPeek(
            TpDailyTaskEnum executing,
            TpDailyTaskEnum next,
            LocalDateTime nextExecutionTime,
            int queuedCount) {
    }

    public synchronized boolean scheduleOrRescheduleQueuedTask(
            TpDailyTaskEnum kind,
            AccountDescriptor updatedProfile,
            LocalDateTime nextRun) {
        if (kind == null || updatedProfile == null || nextRun == null) {
            return false;
        }
        DelayedTask ref = DelayedTaskRegistry.create(kind, updatedProfile);
        if (ref == null) {
            return false;
        }
        DelayedTask existing = taskBacklog.stream().filter(ref::equals).findFirst().orElse(null);
        if (existing == null) {
            if (isExecutingTask(kind)) {
                return false;
            }
            ref.reschedule(nextRun);
            ref.setRecurring(true);
            taskBacklog.offer(ref);
            emitInfoTask(ref, "Enqueued with aligned schedule " + nextRun.format(TS_FMT));
            return true;
        }

        taskBacklog.remove(existing);
        existing.setProfile(updatedProfile);
        existing.reschedule(nextRun);
        taskBacklog.offer(existing);
        emitInfoTask(existing, "Schedule realigned to " + nextRun.format(TS_FMT));
        return true;
    }

        // Changed by pernerch | Date: 2026-07-02 | Why: expose overdue runnable snapshot so
        // peer queues on the same emulator can be prioritized before idle behavior closes/suspends.
        public synchronized Optional<OverdueRunnableSnapshot> peekMostRelevantOverdueRunnableTask() {
        LocalDateTime now = LocalDateTime.now();

        return taskBacklog.stream()
            .filter(t -> t.getDelay(TimeUnit.MILLISECONDS) <= 0)
            .max(Comparator
                .comparingInt((DelayedTask t) -> rankingStrategy.getPriority(t))
                .thenComparingLong(t -> Duration.between(t.getScheduled(), now).getSeconds()))
            .map(t -> new OverdueRunnableSnapshot(
                t.getTaskName(),
                t.getTpTask(),
                rankingStrategy.getPriority(t),
                Math.max(0, Duration.between(t.getScheduled(), now).getSeconds()),
                t.getScheduled()));
        }

    /** The earliest non-Initialize task due by {@code horizon}, used to reuse a running emulator. */
    public synchronized Optional<OverdueRunnableSnapshot> peekEarliestTaskDueBy(LocalDateTime horizon) {
        LocalDateTime now = LocalDateTime.now();
        return taskBacklog.stream()
                .filter(t -> t.getTpTask() != TpDailyTaskEnum.INITIALIZE)
                .filter(t -> t.getScheduled() != null && !t.getScheduled().isAfter(horizon))
                .min(Comparator.comparing(DelayedTask::getScheduled))
                .map(t -> new OverdueRunnableSnapshot(
                        t.getTaskName(),
                        t.getTpTask(),
                        rankingStrategy.getPriority(t),
                        Math.max(0, Duration.between(t.getScheduled(), now).getSeconds()),
                        t.getScheduled()));
    }

    public boolean hasRunnableTasksWithin(int maxIdleMin) {
        if (taskBacklog.isEmpty()) return false;
        long capSec = TimeUnit.MINUTES.toSeconds(maxIdleMin);
        return taskBacklog.stream()
                .filter(t -> t.getTpTask() != TpDailyTaskEnum.INITIALIZE)
                .anyMatch(t -> t.getDelay(TimeUnit.SECONDS) < capSec);
    }

    // ---- stamina re-evaluation ---------------------------------------------

    public synchronized int reconsiderStaminaDeferrals(int currentStamina) {
        int moved = 0;
        LocalDateTime now = LocalDateTime.now();

        for (DelayedTask task : new ArrayList<>(taskBacklog)) {
            StaminaDeferral deferral = task.getStaminaDeferral();
            if (deferral == null) {
                continue;
            }

            LocalDateTime revisedWakeAt = deferral.revisedWakeAt(currentStamina, now);
            if (!revisedWakeAt.isBefore(task.getScheduled())) {
                continue;
            }

            LocalDateTime previousWakeAt = task.getScheduled();
            taskBacklog.remove(task);
            task.reschedule(revisedWakeAt);
            taskBacklog.offer(task);
            recordScheduleAdjustment(task);
            emitInfoTask(task, String.format(
                    "External stamina gain: current=%d minimum=%d target=%d floor=%s; wake-up %s -> %s",
                    currentStamina,
                    deferral.minimumRequired(),
                    deferral.regenerationTarget(),
                    deferral.earliestRunnableAt().format(TS_FMT),
                    previousWakeAt.format(TS_FMT),
                    task.getScheduled().format(TS_FMT)));
            moved++;
        }
        return moved;
    }

    private void recordScheduleAdjustment(DelayedTask task) {
        Object distinctKey = task.getDistinctKey();
        String customName = distinctKey == null ? null : distinctKey.toString();
        TaskStateData state = TaskManagementService.shared().lookupTaskState(
                profile.getId(), task.getTpDailyTaskId(), customName);
        if (state == null) {
            state = new TaskStateData();
            state.setProfileId(profile.getId());
            state.setTaskId(task.getTpDailyTaskId());
            state.setCustomTaskName(customName);
            state.setScheduled(true);
            state.setExecuting(false);
        }
        state.setNextExecutionTime(task.getScheduled());
        TaskManagementService.shared().recordTaskState(profile.getId(), state);
        ScheduleService.obtain().persistScheduleAdjustment(
                profile, task.getTpTask(), task.getScheduled(), customName, task.getStaminaDeferral());
    }

    // ---- preemption --------------------------------------------------------

    public synchronized void preemptActiveTask(PreemptionRule rule) {
        DelayedTask replacement = DelayedTaskRegistry.create(rule.getTaskToExecute(), profile);
        if (replacement == null) { emitWarn("Preemption ignored - no mapping for " + rule.getTaskToExecute()); return; }

        boolean shouldSignal = false;
        ExecutionContext ctx = runningContext;
        if (ctx != null) {
            int runningRank  = rankingStrategy.getPriority(ctx.getTask());
            int incomingRank = rankingStrategy.getPriority(replacement);
            if (runningRank > incomingRank) { emitInfo("Preemption blocked - active task outranks"); }
            else { emitWarn("Interrupting " + ctx.getTask().getTaskName() + " for: " + rule.getRuleName()); shouldSignal = true; }
        }

        if (taskBacklog.remove(replacement)) emitInfo("Moved " + replacement.getTaskName() + " to NOW");
        else                                  emitInfo("Injecting " + replacement.getTaskName() + " NOW");
        enqueue(replacement);
        if (shouldSignal && ctx != null) ctx.preempt(rule);
    }

    // ---- lifecycle ---------------------------------------------------------

    public void start() {
        if (statusModel.isRunning()) return;
        if (executor.isAlive()) {
            throw new IllegalStateException("Cannot start queue while its previous worker is still alive: "
                    + profile.getName());
        }
        // Changed by pernerch | Date: 2026-07-04 | Why: reset startup Initialize gate on each queue start.
        forceInitialInitialize = true;
        shuttingDown = false;
        stoppedCleanly = false;
        profileCooldownStatus = null;
        idleWakeInitializationPending = false;
        idleWakeInitializationForceNow = false;
        startupRequiredAfterRelease = false;
        consecutiveTickFailures = 0;
        claimedTask = null;
        statusModel.setRunning(true);
        executor.start(this::mainLoop, "TaskQueue-" + profile.getName());
    }

    public void requestStop() {
        shuttingDown = true;
        statusModel.setRunning(false);
        sessionOrigin = null;
        ExecutionContext context = runningContext;
        if (context != null) {
            context.cancel();
        }
        executor.interrupt();
    }

    public StopResult awaitStop(Duration timeout) {
        String activeTask = activeTaskName();
        TaskQueueExecutor.AwaitResult result = executor.awaitTermination(timeout);
        StopResult stopResult = new StopResult(profile.getId(), profile.getName(), activeTask,
                StopStatus.valueOf(result.termination().name()), result.elapsedMillis());
        if (stopResult.terminated()) {
            completeStop();
        } else {
            String reason = result.termination() == TaskQueueExecutor.Termination.TIMED_OUT
                    ? "shutdown deadline exceeded"
                    : "shutdown waiter interrupted";
            broadcastStatus("STOPPING - " + reason);
            emitError("Queue still active after stop request: task=" + activeTask
                    + ", reason=" + reason + ", waitedMs=" + result.elapsedMillis());
        }
        return stopResult;
    }

    public StopResult stop() {
        requestStop();
        return awaitStop(Duration.ofSeconds(10));
    }

    public boolean hasLiveExecutor() {
        return executor.isAlive();
    }

    private synchronized void completeStop() {
        if (stoppedCleanly) {
            return;
        }
        stoppedCleanly = true;
        statusModel.reset();
        taskBacklog.clear();
        activeHoursHolds.clear();
        broadcastStatus("NOT RUNNING");
        emitInfo("TaskQueue stopped after worker termination");
    }

    private String activeTaskName() {
        ExecutionContext context = runningContext;
        return context == null ? "none" : context.getTask().getTaskName();
    }

    public void pause()  { statusModel.userPause(); broadcastStatus("PAUSE REQUESTED"); emitInfo("Queue paused"); }
    public void resume() {
        profileCooldownStatus = null;
        statusModel.setPaused(false);
        statusModel.setUserPaused(false);
        if (statusModel.isIdleTimeExceeded()) {
            idleWakeInitializationPending = true;
            idleWakeInitializationForceNow = true;
        }
        statusModel.setDelayUntil(LocalDateTime.now());
        broadcastStatus("RESUMING");
        emitInfo("Queue resumed");
    }

    // ---- run-now -----------------------------------------------------------

    public synchronized void runNow(TpDailyTaskEnum kind, boolean recurring) {
        DelayedTask ref = DelayedTaskRegistry.create(kind, profile);
        if (ref == null) { emitWarn("Task not found: " + kind); return; }
        statusModel.setNeedsReconnect(true);

        DelayedTask present = taskBacklog.stream().filter(ref::equals).findFirst().orElse(null);
        if (present != null) {
            taskBacklog.remove(present);
            present.setProfile(profile);
            present.clearStaminaDeferral();
            present.reschedule(LocalDateTime.now());
            present.setRecurring(recurring);
            taskBacklog.offer(present);
            startedByOperator.put(present, present.getScheduled());
            emitInfoTask(present, "Rescheduled " + kind + " to NOW");
        } else {
            ref.reschedule(LocalDateTime.now());
            ref.setRecurring(recurring);
            taskBacklog.offer(ref);
            startedByOperator.put(ref, ref.getScheduled());
            emitInfoTask(ref, "Enqueued " + kind + " for immediate execution");
        }

        TaskStateData st = new TaskStateData();
        st.setProfileId(profile.getId()); st.setTaskId(kind.getId());
        st.setScheduled(true); st.setExecuting(false);
        st.setLastExecutionTime(LocalDateTime.now()); st.setNextExecutionTime(ref.getScheduled());
        TaskManagementService.shared().recordTaskState(profile.getId(), st);
    }

    // ========================================================================
    //  Main loop
    // ========================================================================

    private void mainLoop() {
        runGuarded(() -> {
            if (outsideActiveHours().isEmpty()) {
                acquireSlot();
            }
        });
        while (statusModel.isRunning() && !shuttingDown) {
            runGuarded(this::runSchedulerTick);
        }
    }

    private void runGuarded(Runnable step) {
        try {
            step.run();
            consecutiveTickFailures = 0;
        } catch (Throwable failure) {
            recoverFromTickFailure(failure);
        }
    }

    /** Keeps the worker alive: an error that escaped here would end the queue without a log line. */
    private void recoverFromTickFailure(Throwable failure) {
        // Clear a leftover interrupt so it cannot fail every retry. requestStop sets
        // shuttingDown before it interrupts, so a real stop is still seen below.
        boolean interrupted = Thread.interrupted();
        if (shuttingDown || !statusModel.isRunning()) {
            logger.info("{} - Queue loop ended during shutdown: {}", profile.getName(), describeFailure(failure));
            return;
        }
        int failures = consecutiveTickFailures + 1;
        consecutiveTickFailures = failures;
        Duration delay = SchedulerFailurePolicy.retryDelay(failures);
        try {
            logger.error(profile.getName() + " - Unexpected scheduler error (consecutive=" + failures
                    + ", interrupted=" + interrupted + ", holdsSlot=" + (sessionOrigin != null)
                    + "). The queue stays alive and retries in " + delay.toSeconds() + "s.", failure);
            requeueClaimedTask();
            LoggingService.obtain().emit(TpMessageSeverityEnum.ERROR, "TaskQueue", profile.getName(),
                    "Unexpected scheduler error: " + describeFailure(failure)
                            + ". Retrying in " + delay.toSeconds() + "s.");
            if (SchedulerFailurePolicy.mustYield(failures) && sessionOrigin != null) {
                emitWarn("The scheduler failed " + failures
                        + " times in a row. Releasing the emulator so other profiles can run.");
                noteFinishedPass();
                releaseSlotAndQuitEmulator();
                markIdleUntilNextTurn();
            }
        } catch (Throwable recoveryFailure) {
            logger.error(profile.getName() + " - Scheduler recovery was incomplete", recoveryFailure);
        }
        sleepAfterTickFailure(delay);
    }

    protected void sleepAfterTickFailure(Duration delay) {
        try {
            Thread.sleep(delay.toMillis());
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    /** Returns a task that was selected but never re-queued. Its unknown outcome is not recorded as a run. */
    private synchronized void requeueClaimedTask() {
        DelayedTask task = claimedTask;
        claimedTask = null;
        if (task == null || taskBacklog.contains(task)) {
            return;
        }
        LocalDateTime lastRun = task.getLastExecutionTime();
        boolean started = lastRun != null && !lastRun.isBefore(claimedAt);
        if (started && !task.isRecurring()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (task.getScheduled() == null || !task.getScheduled().isAfter(now)) {
            task.reschedule(now.plus(TaskFailureIncidentService.DEFAULT_UNHANDLED_RETRY_DELAY));
        }
        taskBacklog.offer(task);
        emitWarn("Kept " + task.getTaskName() + " in the queue after the error. Next attempt: "
                + task.getScheduled().format(TS_FMT));
    }

    void runSchedulerTick() {
        statusModel.loopStarted();
        profile = ProfileRosterCache.accounts().stream()
                .filter(p -> p.getId().equals(profile.getId())).findFirst().orElse(profile);

        if (statusModel.isPaused()) {
            onPausedTick();
            return;
        }

        if (holdOutsideActiveHours()) {
            return;
        }

        followBearTrapTurn();

        if (!prepareIdleQueueForExecution()) {
            if (!statusModel.getLoopState().isExecutedTask() && !statusModel.isPaused()) {
                finishIdleSchedulerTick();
            }
            return;
        }

        if (waitingForAnotherProfile()) {
            finishIdleSchedulerTick();
            return;
        }
        if (requiresSlotAcquisition(sessionOrigin)) {
            emitInfo("No active device lease - re-acquiring slot");
            acquireSlot();
            if (requiresSlotAcquisition(sessionOrigin)) {
                finishIdleSchedulerTick();
                return;
            }
        } else if (statusModel.isReadyToReconnect()
                && !deviceBridge.isRunningCached(profile.getEmulatorNumber())) {
            emitInfo("Device offline - re-acquiring slot");
            acquireSlot();
        }
        if (releaseForSharedBearTrap()) return;
        if (yieldSlotToSharedBearTrap()) return;
        // Time spent before the trap must not end the account's visit in the middle of it.
        if (!BearTrapTurns.holdsTurn(profile)) {
            if (enforceSessionCap()) return;
            if (yieldExpiredTurn()) return;
        }
        if (yieldToPriorityBearPeer()) return;
        if (BearTrapTurns.turnPassed(profile)) {
            finishIdleSchedulerTick();
            return;
        }

        DelayedTask chosen = selectNextTask();

        if (chosen != null && needsStartupAfterRelease(chosen)) {
            enqueue(chosen);
            emitInfoTask(chosen, "Running Initialize before " + chosen.getTaskName()
                    + " because this profile released its emulator.");
            idleWakeInitializationPending = true;
            idleWakeInitializationForceNow = true;
            runIdleWakeInitialization();
            if (!statusModel.getLoopState().isExecutedTask() && !statusModel.isPaused()) {
                finishIdleSchedulerTick();
            }
            return;
        }

        if (chosen != null) {
            claimedAt = LocalDateTime.now();
            claimedTask = chosen;
            keepingDeviceWhileTasksGather = false;
            statusModel.getLoopState().setExecutedTask(executeTask(chosen));
            if (startsEmulator(chosen) && !requiresSlotAcquisition(sessionOrigin) && !statusModel.isPaused()) {
                startupRequiredAfterRelease = false;
            }
            claimedTask = null;
            clearIdleHold();
        } else if (!statusModel.isPaused() && !startupRequiredAfterRelease) {
            tryIdleInjection();
        }

        if (shouldHandleIdleTransitions(statusModel)) handleIdleTransitions();

        if (!statusModel.getLoopState().isExecutedTask() && !statusModel.isPaused()) {
            finishIdleSchedulerTick();
        }
    }

    boolean holdsSlot() {
        return !requiresSlotAcquisition(sessionOrigin);
    }


    private void followBearTrapTurn() {
        if (!BearTrapTurns.enabled(profile)) {
            return;
        }
        followBearTrapChoice();
        if (BearTrapTurns.holdsTurn(profile)) {
            BearTrapTurns.window(profile).ifPresent(window -> {
                // A saved schedule may still point at the configured preparation start.
                if (moveBearTrap(LocalDateTime.now(), local(window.end()), true)) {
                    emitInfo("Bear Trap turn started. Running Bear Trap now.");
                }
            });
        } else if (!holdsSlot() && BearTrapTurns.sharedTrapOver(profile) && bearTrapDue()) {
            settleSharedBearTrap();
        }
    }

    /** The chosen trap moves when other accounts take its places or a planned trap is missed. */
    private void followBearTrapChoice() {
        long now = System.currentTimeMillis();
        if (now - lastTrapChoiceCheckMs < TRAP_CHOICE_CHECK_MS || !BearTrapChoices.flexible(profile)) {
            return;
        }
        lastTrapChoiceCheckMs = now;
        BearTrapTurns.rememberChoice(profile);
        if (BearTrapTurns.holdsTurn(profile)) {
            return;
        }
        BearTrapParticipationSchedule.resolve(profile).ifPresent(plan -> {
            LocalDateTime queued = taskBacklog.stream()
                    .filter(task -> task.getTpTask() == TpDailyTaskEnum.BEAR_TRAP && task.getScheduled() != null)
                    .map(DelayedTask::getScheduled).findFirst().orElse(null);
            // After a trap the due task, or the settling below, still has to resume the other tasks.
            if (queued == null || plan.urgentForSlot()
                    || (!queued.isAfter(LocalDateTime.now()) && BearTrapTurns.tookPart(profile))) {
                return;
            }
            if (Duration.between(queued, plan.nextRun()).abs().compareTo(BEAR_TRAP_RETRY_GRACE) > 0
                    && moveBearTrap(plan.nextRun(), null, false)) {
                emitInfo("Next Bear Trap is trap " + plan.trapNumber() + ". Running at "
                        + plan.nextRun().format(TS_FMT) + ".");
            }
        });
    }

    /** Starting every emulator after the trap only to plan the next one would hold up the other profiles. */
    private void settleSharedBearTrap() {
        Optional<BearTrapParticipationSchedule.Plan> plan = BearTrapParticipationSchedule.resolve(profile);
        if (plan.isEmpty() || !plan.get().nextRun().isAfter(LocalDateTime.now())) {
            return;
        }
        moveBearTrap(plan.get().nextRun(), null, false);
        emitInfo("Bear Trap is over. Next run at " + plan.get().nextRun().format(TS_FMT) + ".");
        if (BearTrapTurns.leave(profile)) {
            if (Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, Boolean.class))) {
                runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
            }
            if (Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL, Boolean.class))) {
                runNow(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, true);
            }
        }
    }

    private boolean bearTrapDue() {
        return taskBacklog.stream().anyMatch(task -> task.getTpTask() == TpDailyTaskEnum.BEAR_TRAP
                && task.getScheduled() != null && task.getDelay(TimeUnit.MILLISECONDS) <= 0);
    }

    /**
     * @param onlyLaterThanNow moves only a task that is not due yet and lies before {@code limit},
     *        leaving a short retry alone
     */
    private boolean moveBearTrap(LocalDateTime to, LocalDateTime limit, boolean onlyLaterThanNow) {
        DelayedTask moved = null;
        synchronized (this) {
            for (DelayedTask task : taskBacklog) {
                LocalDateTime at = task.getScheduled();
                if (task.getTpTask() != TpDailyTaskEnum.BEAR_TRAP || at == null) {
                    continue;
                }
                if (onlyLaterThanNow && (!at.isAfter(to.plus(BEAR_TRAP_RETRY_GRACE)) || !at.isBefore(limit))) {
                    return false;
                }
                taskBacklog.remove(task);
                task.reschedule(to);
                taskBacklog.offer(task);
                moved = task;
                break;
            }
        }
        if (moved != null) {
            // Loading the queue derives this schedule again, so the move stays in memory.
            recordDeferredState(moved);
        }
        return moved != null;
    }

    private static LocalDateTime local(java.time.Instant at) {
        return LocalDateTime.ofInstant(at, ZoneId.systemDefault());
    }

    /** Frees the slot for the next Bear Trap account when that account is on another emulator. */
    private boolean releaseForSharedBearTrap() {
        if (!holdsSlot() || runningContext != null || !BearTrapTurns.sharesSlots(profile.getEmulatorNumber())
                || BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile)) {
            return false;
        }
        if (yieldToPriorityBearPeer()) {
            return true;
        }
        emitInfo("Releasing the emulator slot for the next Bear Trap account.");
        releaseSlotAndQuitEmulator();
        noteFinishedPass();
        markIdleUntilNextTurn();
        return true;
    }

    /**
     * Ordinary visits lasted 7 minutes at the median and up to 20 on 2026-12-30, longer than the
     * preparation of a shared trap can wait. The running task has finished; due tasks stay due.
     */
    private boolean yieldSlotToSharedBearTrap() {
        if (!holdsSlot() || runningContext != null || BearTrapTurns.sharesSlots(profile.getEmulatorNumber())
                || BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile)
                || slotUrgency.current().urgent() || BearTrapOutsideHours.visitOpen(profile)
                || !BearTrapTurns.slotWanted()) {
            return false;
        }
        emitInfo("A Bear Trap account is waiting for an emulator slot. Releasing this one.");
        releaseSlotAndQuitEmulator();
        noteFinishedPass();
        markIdleUntilNextTurn();
        return true;
    }

    private boolean prepareIdleQueueForExecution() {
        if (waitingForAnotherProfile()) {
            return false;
        }
        if (idleWakeInitializationPending) {
            return runIdleWakeInitialization();
        }
        if (!statusModel.isIdleTimeExceeded()) {
            return true;
        }

        // Without the emulator the next run is a change of accounts, which may wait for more work.
        boolean mayWait = requiresSlotAcquisition(sessionOrigin) && !switchWait().isZero();
        LocalDateTime nextRun = (mayWait ? turnReadyAt()
                : Optional.ofNullable(taskBacklog.peek()).map(DelayedTask::getScheduled))
                .orElse(statusModel.getDelayUntil());
        boolean dueNow = mayWait ? isReadyForTurn() : hasDueWork();
        boolean taskApproaching = nextRun != null
                && !LocalDateTime.now().plusMinutes(1).isBefore(nextRun);
        // Due work must join the global slot queue immediately. Waiting for the
        // idle-minute requeue left starved profiles invisible to fairness checks.
        if (!taskApproaching && !dueNow) {
            // With a wait, a turn starts when enough work has gathered and not after some idle time.
            if (!mayWait && requeueIdleProfile()) {
                int limit = resolvePositiveIdleLimit();
                deferNextTaskForTurn(limit, LocalDateTime.now());
                clearIdleHold();
                emitInfo("Idle for " + limit
                        + " min. Moving this profile to the queue so it can start on its next turn.");
                return true;
            }
            return !requiresSlotAcquisition(sessionOrigin);
        }

        idleWakeInitializationPending = true;
        idleWakeInitializationForceNow = true;
        return runIdleWakeInitialization();
    }

    private boolean runIdleWakeInitialization() {
        if (!idleWakeInitializationForceNow && hasDeferredIdleWakeInitialize()) {
            return false;
        }

        if (requiresSlotAcquisition(sessionOrigin)) {
            emitInfo("Next task approaching - re-acquiring slot");
            acquireSlot();
            if (requiresSlotAcquisition(sessionOrigin)) {
                return false;
            }
        } else {
            emitInfo("Next task approaching - resuming active slot");
        }

        DelayedTask initialize = takeIdleWakeInitialize(idleWakeInitializationForceNow);
        if (initialize == null) {
            return false;
        }
        idleWakeInitializationForceNow = false;
        if (initialize.getDelay(TimeUnit.MILLISECONDS) > 0) {
            return false;
        }

        boolean initialized = executeTask(initialize);
        statusModel.getLoopState().setExecutedTask(initialized);
        if (initialized) {
            startupRequiredAfterRelease = false;
            idleWakeInitializationPending = false;
            idleWakeInitializationForceNow = false;
            clearIdleHold();
        } else if (BearTrapTurns.turnPassed(profile) && !requiresSlotAcquisition(sessionOrigin)) {
            // Keep the lease so that this tick can hand it to the account whose turn it is.
            stopBlockedGameProcess(initialize);
            idleWakeInitializationPending = false;
            idleWakeInitializationForceNow = false;
            clearIdleHold();
            return true;
        } else if (!statusModel.isPaused()) {
            deferFailedIdleWakeInitialize(initialize);
            if (!requiresSlotAcquisition(sessionOrigin)) {
                releaseSlotAndQuitEmulator();
            }
            noteFinishedPass();
        }
        return false;
    }

    /**
     * Every path that gives up the lease closes the emulator or hands it to a sibling, so
     * the next work on a new lease starts with Initialize. On 21-27 Dec 2026 the idle
     * requeue path ran 21 normal tasks on a stopped emulator.
     */
    private boolean needsStartupAfterRelease(DelayedTask chosen) {
        if (!startupRequiredAfterRelease || startsEmulator(chosen)
                || BearTrapProtectionPolicy.evaluateTask(profile, chosen.getTpTask()).blocked()) {
            return false;
        }
        return !skipTutorialEnabled();
    }

    private boolean skipTutorialEnabled() {
        return Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.SKIP_TUTORIAL_ENABLED_BOOL, Boolean.class));
    }

    private static boolean startsEmulator(DelayedTask task) {
        return task.getTpTask() == TpDailyTaskEnum.INITIALIZE || task.getTpTask() == TpDailyTaskEnum.SKIP_TUTORIAL;
    }

    private synchronized boolean hasDeferredIdleWakeInitialize() {
        return taskBacklog.stream()
                .filter(task -> task.getTpTask() == TpDailyTaskEnum.INITIALIZE)
                .anyMatch(task -> task.getDelay(TimeUnit.MILLISECONDS) > 0);
    }

    private synchronized void deferFailedIdleWakeInitialize(DelayedTask attemptedInitialize) {
        boolean retryAlreadyQueued = taskBacklog.stream()
                .anyMatch(task -> task.getTpTask() == TpDailyTaskEnum.INITIALIZE);
        if (retryAlreadyQueued) {
            return;
        }

        attemptedInitialize.setRecurring(true);
        attemptedInitialize.reschedule(LocalDateTime.now()
                .plus(TaskFailureIncidentService.DEFAULT_UNHANDLED_RETRY_DELAY));
        taskBacklog.offer(attemptedInitialize);
        recordScheduleAdjustment(attemptedInitialize);
        emitWarnTask(attemptedInitialize,
                "Idle wake Initialize failed; retrying before normal work at "
                        + attemptedInitialize.getScheduled().format(TS_FMT));
    }

    private synchronized DelayedTask takeIdleWakeInitialize(boolean forceNow) {
        if (isExecutingTask(TpDailyTaskEnum.INITIALIZE)) {
            return null;
        }

        DelayedTask queuedInitialize = taskBacklog.stream()
                .filter(task -> task.getTpTask() == TpDailyTaskEnum.INITIALIZE)
                .findFirst()
                .orElse(null);
        if (queuedInitialize != null) {
            if (!forceNow && queuedInitialize.getDelay(TimeUnit.MILLISECONDS) > 0) {
                return null;
            }
            taskBacklog.remove(queuedInitialize);
            if (forceNow) {
                queuedInitialize.reschedule(LocalDateTime.now());
            }
            return queuedInitialize;
        }

        DelayedTask initialize = createIdleWakeInitializeTask();
        if (initialize == null) {
            emitError("Cannot resume idle queue because Initialize could not be created");
            return null;
        }
        initialize.reschedule(LocalDateTime.now());
        return initialize;
    }

    private void finishIdleSchedulerTick() {
        maybeCloseUnownedEmulators();
        String nextLabel = taskBacklog.isEmpty() ? "None" : taskBacklog.peek().getTaskName();
        broadcastStatus("Idle " + formatCountdown(statusModel.getDelayUntil()) + "\nNext: " + nextLabel);
        statusModel.getLoopState().endLoop();
        long nap = Math.max(0, TICK_INTERVAL_MS - statusModel.getLoopState().getDuration());
        sleepSchedulerTick(nap);
    }

    protected boolean closesUnownedEmulators() {
        return true;
    }

    /**
     * A running emulator with no slot owner is closed once it has stayed
     * that way for the configured idle time.
     */
    private void maybeCloseUnownedEmulators() {
        if (!closesUnownedEmulators() || !resolveIdleBehavior().requiresIdleTimeout()) {
            return;
        }
        long now = System.currentTimeMillis();
        long previous = lastUnownedSweepMs.get();
        if (previous != 0 && now - previous < UNOWNED_EMULATOR_SWEEP_MS) {
            return;
        }
        if (!lastUnownedSweepMs.compareAndSet(previous, now)) {
            return;
        }

        Set<String> running = runningEnabledEmulators(
                ProfileRosterCache.accounts(),
                deviceBridge::isRunningCached,
                (emulator, ex) -> emitWarn("Could not check emulator " + emulator + ": " + ex.getMessage()));
        int idleMinutes = resolvePositiveIdleLimit();
        int maxRunning = deviceBridge.getMaxRunningEmulators();
        Set<String> slotted = deviceBridge.slottedDeviceIndexes();
        Set<String> reserved = deviceBridge.reservedHandoffDeviceIndexes();
        for (String emulator : UNOWNED_EMULATORS.selectForClose(
                running, slotted, reserved, now, idleMinutes * 60_000L, maxRunning)) {
            try {
                deviceBridge.closeEmulator(emulator);
                String reason = running.size() > maxRunning
                        ? ("because running emulators exceeded max " + maxRunning)
                        : ("after it stayed running without an active profile for "
                                + idleMinutes + " minutes");
                emitInfo("Closed emulator " + emulator + " " + reason + ".");
            } catch (RuntimeException ex) {
                emitWarn("Could not close idle emulator " + emulator + ": " + ex.getMessage());
            }
        }
    }

    /**
     * Package-visible for unit tests. Probes each enabled profile's emulator once, not once
     * per profile: several profiles share an emulator and each MuMu state probe leaks a
     * MuMuNxMain thread.
     */
    static Set<String> runningEnabledEmulators(
            Collection<AccountDescriptor> accounts,
            Predicate<String> isRunning,
            BiConsumer<String, RuntimeException> onProbeFailure) {
        Set<String> emulators = new LinkedHashSet<>();
        for (AccountDescriptor account : accounts) {
            if (account == null || !Boolean.TRUE.equals(account.getEnabled())) {
                continue;
            }
            String emulator = account.getEmulatorNumber();
            if (emulator != null && !emulator.isBlank()) {
                emulators.add(emulator);
            }
        }
        Set<String> running = new LinkedHashSet<>();
        for (String emulator : emulators) {
            try {
                if (isRunning.test(emulator)) {
                    running.add(emulator);
                }
            } catch (RuntimeException ex) {
                onProbeFailure.accept(emulator, ex);
            }
        }
        return running;
    }

    DelayedTask createIdleWakeInitializeTask() {
        return DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile);
    }

    protected void sleepSchedulerTick(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            if (!shuttingDown) {
                Thread.currentThread().interrupt();
            }
        }
    }

    synchronized DelayedTask selectNextTask() {
        DelayedTask head = taskBacklog.peek();
        if (head == null) { statusModel.setDelayUntil(LocalDateTime.now().plusSeconds(1)); return null; }
        if (head.getDelay(TimeUnit.MILLISECONDS) > 0) { statusModel.setDelayUntil(head.getScheduled()); return null; }

        List<DelayedTask> batch = new ArrayList<>();
        batch.add(taskBacklog.poll());
        while (taskBacklog.peek() != null && taskBacklog.peek().getDelay(TimeUnit.MILLISECONDS) <= 0)
            batch.add(taskBacklog.poll());

        DelayedTask winner = batch.stream()
                .max(Comparator.comparingInt(rankingStrategy::getPriority))
                .orElse(batch.get(0));
        batch.stream().filter(t -> t != winner).forEach(taskBacklog::offer);
        return winner;
    }

    private void tryIdleInjection() {
        if (BearTrapProtectionPolicy.isFullPauseActive(profile)) return;
        if (BearTrapOutsideHours.visitOpen(profile, LocalDateTime.now(activeHoursClock))) return;

        InjectionRule pending = GlobalMonitorService.getInstance().pollPendingInjection(profile.getId());
        if (pending == null) return;
        broadcastStatus("Injection: " + pending.getRuleName());
        emitInfo("Running idle injection: " + pending.getRuleName());
        try {
            DelayedTask stub = DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile);
            stub.setTaskName("Idle Injection");
            pending.executeInjection(EmulatorController.getInstance(), profile, stub);
        } catch (Exception ex) { emitError("Injection error: " + ex.getMessage()); }
        statusModel.getLoopState().setExecutedTask(true);
    }

    // ---- task dispatch -----------------------------------------------------

    boolean executeTask(DelayedTask task) {
        if (shuttingDown) {
            emitInfo("Skipping task execution during shutdown: " + task.getTaskName());
            return false;
        }
        if (deferForBearTrapProtection(task)) {
            return false;
        }
        if (deferOutsideActiveHours(task)) {
            return false;
        }
        if (task.getTpTask() == TpDailyTaskEnum.INITIALIZE
                && !idleWakeInitializationPending
                && !shouldRunInitialize()) {
            emitInfoTask(task, "Skipping Initialize - no imminent tasks"); return false;
        }
        LocalDateTime priorSchedule = task.getScheduled();
        TaskStateData st = recordPreExecution(task);
        long t0 = System.currentTimeMillis();
        LocalDateTime startedAt = LocalDateTime.now();
        TaskRunOutcome runOutcome = TaskRunOutcome.FAILED;
        String runDetail = null;
        task.runWarnings().reset();
        boolean ok;
        ExecutionContext ctx = new ExecutionContext(task);
        synchronized (this) {
            runningContext = ctx;
            if (shuttingDown) {
                ctx.cancel();
            }
        }
        try {
            emitInfoTask(task, "Executing: " + task.getTaskName());
            broadcastStatus("Executing " + task.getTaskName());
            AnalyticsService.getInstance().trackTaskStarted(task.getTaskName());
            task.setLastExecutionTime(LocalDateTime.now());
            task.run();
            runOutcome = TaskRunOutcome.COMPLETED;
            // Keep the initial force flag until Initialize reports success. A profile cooldown
            // persists and re-enqueues Initialize for the requested retry time instead.
            if (task.getTpTask() == TpDailyTaskEnum.INITIALIZE && !task.isRecurring()) {
                forceInitialInitialize = false;
            }
            long elapsed = (System.currentTimeMillis() - t0) / 1000;
            LocalDateTime scheduledAfterRun = task.getScheduled();
            emitInfoTask(task, "Completed: " + task.getTaskName() + " scheduled="
                    + (scheduledAfterRun != null ? scheduledAfterRun.format(TS_FMT) : "none"));
            AnalyticsService.getInstance().trackTaskCompleted(task.getTaskName(), "success", elapsed);
            ok = true;
            checkDailyMissionFollow(task);
            try {
                TaskFailureIncidentService.obtain().recordSuccess(
                        profile.getId(), incidentTaskKey(task));
            } catch (RuntimeException exception) {
                emitWarnTask(task, "Could not reset persistent task-failure state: "
                        + exception.getMessage());
            }
        } catch (dev.frostguard.engine.error.TaskPreemptedException ex) {
            emitWarnTask(task, "PREEMPTED: " + ex.getReasoning());
            AnalyticsService.getInstance().trackTaskCompleted(task.getTaskName(), "preempted", (System.currentTimeMillis()-t0)/1000);
            task.reschedule(LocalDateTime.now()); ok = false;
            runOutcome = TaskRunOutcome.PREEMPTED;
            runDetail = ex.getReasoning();
        } catch (Exception ex) {
            if (shuttingDown) {
                emitInfo("Task interrupted during shutdown: " + task.getTaskName());
                ok = false;
            } else {
                runOutcome = ex instanceof ProfileCooldownException
                        ? TaskRunOutcome.COOLDOWN : TaskRunOutcome.FAILED;
                runDetail = describeFailure(ex);
                routeError(task, ex);
                AnalyticsService.getInstance().trackTaskCompleted(task.getTaskName(), "failed", (System.currentTimeMillis()-t0)/1000);
                ok = false;
            }
        } catch (Throwable failure) {
            logger.error(profile.getName() + " - Task failed before it could finish: " + task.getTaskName(), failure);
            emitErrorTask(task, "Task failed before it could finish: "
                    + failure.getClass().getSimpleName() + ": " + failure.getMessage());
            AnalyticsService.getInstance().trackTaskCompleted(
                    task.getTaskName(), "failed", (System.currentTimeMillis() - t0) / 1000);
            if (task.isRecurring()) {
                task.reschedule(LocalDateTime.now().plusMinutes(1));
            }
            ok = false;
            runDetail = describeFailure(failure);
        } finally {
            synchronized (this) { if (runningContext != null) runningContext.clear(); runningContext = null; }
            if (!shuttingDown) {
                handleReschedule(task, priorSchedule);
                recordPostExecution(task, st);
                recordRunHistory(task, startedAt, runOutcome, runDetail);
            }
        }
        return ok;
    }

    private void recordRunHistory(DelayedTask task, LocalDateTime startedAt,
            TaskRunOutcome outcome, String failureDetail) {
        TaskRunWarnings warnings = task.runWarnings();
        String detail = failureDetail != null ? failureDetail : warnings.first();
        try {
            TaskRunHistoryService.obtain().record(new TaskRunRecordData(
                    profile.getId(), profile.getName(), task.getTaskName(),
                    startedAt, LocalDateTime.now(), outcome, warnings.count(), detail,
                    task.isRecurring() ? task.getScheduled() : null));
        } catch (RuntimeException exception) {
            emitWarnTask(task, "Could not record task run history: " + exception.getMessage());
        }
    }

    private static String describeFailure(Throwable failure) {
        String message = failure.getMessage();
        return failure.getClass().getSimpleName()
                + (message == null || message.isBlank() ? "" : ": " + message.strip());
    }

    private boolean deferForBearTrapProtection(DelayedTask task) {
        BearTrapProtectionPolicy.Decision decision =
                BearTrapProtectionPolicy.evaluateTask(profile, task.getTpTask());
        if (!decision.blocked()) {
            return false;
        }

        LocalDateTime retryAt = LocalDateTime.ofInstant(
                decision.releaseAt(), ZoneId.systemDefault());
        task.reschedule(retryAt);
        enqueue(task);

        String reason = decision.reason() == BearTrapProtectionPolicy.BlockReason.ALL_TASKS
                ? "all scheduled tasks are paused"
                : "the task can start a rally";
        emitInfoTask(task, "Bear Trap " + decision.trapNumbers()
                + " protection window is active and " + reason
                + ". Deferred until " + retryAt.format(TS_FMT));
        persistBearTrapDeferral(task, retryAt);
        return true;
    }

    private void persistBearTrapDeferral(DelayedTask task, LocalDateTime retryAt) {
        try {
            recordDeferredState(task);
            ScheduleService.obtain().persistNextSchedule(
                    profile, task.getTpTask(), retryAt, distinctTaskLabel(task));
        } catch (Exception ex) {
            emitWarnTask(task, "Could not persist Bear Trap deferral: " + ex.getMessage());
        }
    }

    /** Test hook: the clock that decides whether the profile is inside its active hours. */
    void useActiveHoursClock(Clock clock) {
        this.activeHoursClock = clock;
    }

    /** Returns when the profile's active hours or its Bear Trap next open, or empty while it may run. */
    Optional<LocalDateTime> outsideActiveHours() {
        return BearTrapOutsideHours.nextOpening(profile, LocalDateTime.now(activeHoursClock));
    }

    private Optional<LocalDateTime> outsideActiveHours(DelayedTask task) {
        return BearTrapOutsideHours.nextOpening(
                profile, task.getTpTask(), LocalDateTime.now(activeHoursClock));
    }

    /**
     * Outside the profile's active hours every queued task that would start
     * before the next opening moves to that opening. Nothing runs, and the
     * profile gives up its emulator so other profiles can use it. A task that
     * was already running when the hours closed has finished by the time this
     * tick runs.
     *
     * <p>The move is kept in memory only. The saved schedule stays the task's own, so once the
     * hours open, change or are removed, here or across a restart, the task is due when it
     * would have been. Saving the opening instead left 103 tasks waiting for a midnight that no
     * longer applied after the operator removed the hours (22 Dec 2026).</p>
     *
     * <p>A Bear Trap visit ({@link BearTrapOutsideHours}) opens for its own tasks only. The others
     * stay with the opening of the hours while the profile plays the trap.</p>
     */
    boolean holdOutsideActiveHours() {
        releaseOutdatedActiveHoursHolds();
        List<DelayedTask> deferred = deferBacklogUntilOpening();
        if (!deferred.isEmpty()) {
            deferred.forEach(this::recordDeferredState);
            emitInfo("Outside active hours (" + ProfileActiveHours.of(profile).describe()
                    + "). Deferred " + deferred.size() + " task(s) until " + deferred.stream()
                            .map(task -> task.getScheduled().format(TS_FMT)).distinct().sorted()
                            .collect(Collectors.joining(" or ")));
        }
        Optional<LocalDateTime> opensAt = outsideActiveHours();
        if (opensAt.isEmpty()) {
            return false;
        }
        LocalDateTime opening = opensAt.get();
        if (!requiresSlotAcquisition(sessionOrigin)) {
            emitInfo("Outside active hours. Releasing the emulator until " + opening.format(TS_FMT));
            handOffVisit();
        } else if (!statusModel.isIdleTimeExceeded()) {
            markIdleUntilNextTurn();
        }
        statusModel.setDelayUntil(opening);
        broadcastStatus("Outside active hours until " + opening.format(TS_FMT));
        statusModel.getLoopState().endLoop();
        sleepSchedulerTick(Math.max(0, TICK_INTERVAL_MS - statusModel.getLoopState().getDuration()));
        return true;
    }

    private synchronized List<DelayedTask> deferBacklogUntilOpening() {
        List<DelayedTask> deferred = new ArrayList<>();
        for (DelayedTask task : List.copyOf(taskBacklog)) {
            outsideActiveHours(task)
                    .filter(opening -> task.getScheduled() == null || task.getScheduled().isBefore(opening))
                    .ifPresent(opening -> {
                        taskBacklog.remove(task);
                        holdUntilOpening(task, opening);
                        taskBacklog.offer(task);
                        deferred.add(task);
                    });
        }
        return deferred;
    }

    private void holdUntilOpening(DelayedTask task, LocalDateTime opening) {
        activeHoursHolds.put(task, new ActiveHoursHold(task.getScheduled(), opening));
        task.reschedule(opening);
    }

    /**
     * Returns tasks that are no longer held for the opening that applies to them to their own
     * schedule. A task something else has rescheduled since keeps that time.
     */
    private void releaseOutdatedActiveHoursHolds() {
        List<DelayedTask> released = new ArrayList<>();
        synchronized (this) {
            List<DelayedTask> queued = List.copyOf(taskBacklog);
            for (DelayedTask task : List.copyOf(activeHoursHolds.keySet())) {
                ActiveHoursHold hold = activeHoursHolds.get(task);
                if (outsideActiveHours(task).filter(hold.opening()::equals).isPresent()) {
                    continue;
                }
                activeHoursHolds.remove(task);
                if (queued.stream().noneMatch(candidate -> candidate == task)
                        || !hold.opening().equals(task.getScheduled())) {
                    continue;
                }
                taskBacklog.remove(task);
                task.reschedule(hold.ownSchedule() != null ? hold.ownSchedule() : LocalDateTime.now(activeHoursClock));
                taskBacklog.offer(task);
                released.add(task);
            }
        }
        if (!released.isEmpty()) {
            released.forEach(this::recordDeferredState);
            emitInfo("Active hours opened or changed (" + ProfileActiveHours.of(profile).describe()
                    + "). Returned " + released.size() + " task(s) to their own schedule.");
        }
    }

    private record ActiveHoursHold(LocalDateTime ownSchedule, LocalDateTime opening) {
    }

    /** Catches a task enqueued after this tick's active-hours check. */
    private boolean deferOutsideActiveHours(DelayedTask task) {
        Optional<LocalDateTime> opensAt = outsideActiveHours(task);
        if (opensAt.isEmpty()) {
            return false;
        }
        LocalDateTime opening = opensAt.get();
        synchronized (this) {
            holdUntilOpening(task, opening);
            taskBacklog.offer(task);
        }
        emitInfoTask(task, "Outside active hours (" + ProfileActiveHours.of(profile).describe()
                + "). Deferred until " + opening.format(TS_FMT));
        recordDeferredState(task);
        return true;
    }

    private void recordDeferredState(DelayedTask task) {
        String customLabel = distinctTaskLabel(task);
        TaskStateData previous = TaskManagementService.shared().lookupTaskState(
                profile.getId(), task.getTpDailyTaskId(), customLabel);
        TaskStateData deferred = TaskStateData.of(
                profile.getId(),
                task.getTpDailyTaskId(),
                customLabel,
                true,
                false,
                previous != null ? previous.getLastExecutionTime() : task.getLastExecutionTime(),
                task.getScheduled());
        TaskManagementService.shared().recordTaskState(profile.getId(), deferred);
    }

    private String distinctTaskLabel(DelayedTask task) {
        Object key = task.getDistinctKey();
        return key != null ? key.toString() : null;
    }

    // ---- helpers -----------------------------------------------------------

    private boolean isInitializeWorthRunning() {
        if (profile.getConfig(ConfigurationKeyEnum.SKIP_TUTORIAL_ENABLED_BOOL, Boolean.class)) return false;
        int maxIdle = Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                .map(c -> c.get(ConfigurationKeyEnum.MAX_IDLE_TIME_INT.name())).map(Integer::parseInt)
                .orElse(Integer.parseInt(ConfigurationKeyEnum.MAX_IDLE_TIME_INT.getDefaultValue()));
        return hasRunnableTasksWithin(maxIdle);
    }

    private boolean shouldRunInitialize() {
        // Changed by pernerch | Date: 2026-07-04 | Why: keep first Initialize mandatory, then fall back to previous worth-check behavior.
        return forceInitialInitialize
                || (startupRequiredAfterRelease && !skipTutorialEnabled())
                || isInitializeWorthRunning();
    }

    private TaskStateData recordPreExecution(DelayedTask task) {
        TaskStateData s = new TaskStateData();
        s.setProfileId(profile.getId()); s.setTaskId(task.getTpDailyTaskId());
        Object k = task.getDistinctKey(); if (k != null) s.setCustomTaskName(k.toString());
        s.setScheduled(true); s.setExecuting(true);
        s.setLastExecutionTime(LocalDateTime.now()); s.setNextExecutionTime(task.getScheduled());
        TaskManagementService.shared().recordTaskState(profile.getId(), s);
        return s;
    }

    private void recordPostExecution(DelayedTask task, TaskStateData s) {
        if (shuttingDown) {
            emitInfo("Skipping state save during shutdown");
            return;
        }
        s.setExecuting(false); s.setScheduled(task.isRecurring());
        s.setLastExecutionTime(LocalDateTime.now()); s.setNextExecutionTime(task.getScheduled());
        Object k = task.getDistinctKey(); if (k != null) s.setCustomTaskName(k.toString());
        TaskManagementService.shared().recordTaskState(profile.getId(), s);
        if (task.getScheduled() != null) {
            ScheduleService.obtain().persistDailyCompletion(
                    profile, task.getTpTask(), task.getScheduled(), s.getCustomTaskName(), task.getStaminaDeferral());
        }
    }

    private void handleReschedule(DelayedTask task, LocalDateTime before) {
        task.setProfile(profile);
        ConfigurationKeyEnum configKey = task.getTpTask().getConfigKey();
        if (configKey != null && !Boolean.TRUE.equals(profile.getConfig(configKey, Boolean.class))) {
            task.setRecurring(false);
        }
        if (Objects.equals(before, task.getScheduled()) && task.isRecurring()) task.reschedule(LocalDateTime.now());
        if (task.isRecurring()) { emitInfoTask(task, "Next run in: " + GameTimeUtils.formatCountdown(task.getScheduled())); enqueue(task); }
        else emitInfoTask(task, "Task removed from queue");
    }

    void routeError(DelayedTask task, Exception ex) {
        if (ex instanceof ProfileCooldownException cooldown) {
            pauseForProfileCooldown(task, cooldown);
        } else if (ex instanceof HomeNotFoundException) {
            emitErrorTask(task, "Home not found: " + ex.getMessage());
            enqueue(DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile));
        } else if (ex instanceof QuitDialogStuckException) {
            // Screen state is unknown with the dialog still open; recover like HomeNotFound.
            emitErrorTask(task, "Quit dialog stuck: " + ex.getMessage());
            enqueue(DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile));
        } else if (ex instanceof StopExecutionException) {
            emitErrorTask(task, "Execution stopped: " + ex.getMessage());
        } else if (ex instanceof LoggedInElsewhereException elsewhere) {
            onLoggedInElsewhere(task, elsewhere);
        } else if (ex instanceof ProfileInReconnectStateException) {
            onReconnectNeeded((ProfileInReconnectStateException) ex);
        } else if (ex instanceof ADBConnectionException) {
            emitErrorTask(task, "ADB error: " + ex.getMessage());
            enqueue(DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile));
        } else {
            routeUnexpectedFailure(task, ex);
        }
    }

    private void routeUnexpectedFailure(DelayedTask task, Exception failure) {
        LocalDateTime retryAt = LocalDateTime.now()
                .plus(TaskFailureIncidentService.DEFAULT_UNHANDLED_RETRY_DELAY);
        int consecutiveFailures = 0;
        boolean escalated = false;
        try {
            TaskFailureIncidentService.FailureDecision decision =
                    TaskFailureIncidentService.obtain().recordUnhandledFailure(
                            profile.getId(), profile.getName(), incidentTaskKey(task),
                            task.getTaskName(), failure, LocalDateTime.now());
            retryAt = decision.retryAt();
            consecutiveFailures = decision.consecutiveFailures();
            escalated = decision.escalated();
        } catch (RuntimeException persistenceFailure) {
            emitWarnTask(task, "Could not persist the task-failure streak: "
                    + persistenceFailure.getMessage());
        }

        task.setRecurring(true);
        if (task.getScheduled() == null || task.getScheduled().isBefore(retryAt)) {
            task.reschedule(retryAt);
        }
        emitErrorTask(task, "Unexpected " + failure.getClass().getSimpleName()
                + ": " + failure.getMessage()
                + "; consecutiveFailures=" + consecutiveFailures
                + "; retryAt=" + retryAt.format(TS_FMT)
                + (escalated ? "; action-required incident active" : ""));
    }

    private void pauseForProfileCooldown(DelayedTask task, ProfileCooldownException cooldown) {
        LocalDateTime retryAt = cooldown.getRetryAt();
        emitErrorTask(task, "Profile cooldown requested: " + cooldown.getMessage()
                + "; queue paused until " + retryAt.format(TS_FMT));
        applyProfileCooldown(task, statusModel, retryAt);
        boolean immediatelyActionRequired = cooldown.getActionRequiredContext().isPresent();
        profileCooldownStatus = (immediatelyActionRequired ? "ACTION REQUIRED - " : "COOLDOWN - ")
                + cooldown.getMessage() + " - retry " + retryAt.format(TS_FMT);

        boolean gameStopped = stopBlockedGameProcess(task);
        boolean slotReleased = releaseBlockedProfileSlot(task);
        // The failed visit was this profile's turn. Leaving its pass open made finished siblings
        // wait for a profile that could not start, all night (22 Dec 2026).
        noteFinishedPass();
        emitInfoTask(task, "Cooldown resources settled: gameStopped=" + gameStopped
                + ", slotReleased=" + slotReleased
                + ", retryAt=" + retryAt.format(TS_FMT));
        if (immediatelyActionRequired) {
            recordActionRequiredIncident(task, cooldown, gameStopped, slotReleased);
        } else {
            recordCooldownFailureAttempt(task, cooldown, gameStopped, slotReleased);
        }
        broadcastStatus(profileCooldownStatus);
    }

    private void recordActionRequiredIncident(DelayedTask task, ProfileCooldownException cooldown,
            boolean gameStopped, boolean slotReleased) {
        ActionRequiredContext context = cooldown.getActionRequiredContext().orElseThrow();
        try {
            ActionRequiredIncidentService.obtain().report(new ActionRequiredIncidentReport(
                    profile.getId(),
                    profile.getName(),
                    incidentTaskKey(task),
                    task.getTaskName(),
                    context.signature(),
                    context.title(),
                    cooldown.getMessage(),
                    context.expectedState(),
                    context.observedState(),
                    context.lastAction(),
                    context.retryOrFallback(),
                    "gameStopped=" + gameStopped + "; slotReleased=" + slotReleased,
                    cooldown.getRetryAt(),
                    cooldown.getEvidencePath()));
        } catch (RuntimeException exception) {
            emitErrorTask(task, "Could not persist action-required incident: " + exception.getMessage());
        }
    }

    private void recordCooldownFailureAttempt(DelayedTask task, ProfileCooldownException cooldown,
            boolean gameStopped, boolean slotReleased) {
        try {
            TaskFailureIncidentService.obtain().recordFailure(new TaskFailureReport(
                    profile.getId(),
                    profile.getName(),
                    incidentTaskKey(task),
                    task.getTaskName(),
                    defaultIncidentSignature(task, cooldown),
                    "Task remains blocked after repeated recovery attempts",
                    cooldown.getMessage(),
                    "Task reaches its verified completion state",
                    "Bounded recovery ended in a profile cooldown",
                    "The task stopped its bounded recovery and yielded the profile",
                    "Retry at " + cooldown.getRetryAt(),
                    "gameStopped=" + gameStopped + "; slotReleased=" + slotReleased,
                    cooldown.getRetryAt(),
                    TaskFailureIncidentService.DEFAULT_ESCALATION_THRESHOLD,
                    cooldown.getEvidencePath()));
        } catch (RuntimeException exception) {
            emitErrorTask(task, "Could not persist the task-failure streak: " + exception.getMessage());
        }
    }

    private String incidentTaskKey(DelayedTask task) {
        String customLabel = distinctTaskLabel(task);
        return customLabel == null || customLabel.isBlank()
                ? task.getTpTask().name()
                : task.getTpTask().name() + ":" + customLabel;
    }

    private static String defaultIncidentSignature(DelayedTask task, ProfileCooldownException cooldown) {
        String normalized = Optional.ofNullable(cooldown.getMessage()).orElse("profile cooldown")
                .toLowerCase(java.util.Locale.ROOT)
                .replaceAll("\\d+", "#")
                .replaceAll("[^a-z0-9]+", "-")
                .replaceAll("(^-|-$)", "");
        if (normalized.length() > 150) {
            normalized = normalized.substring(0, 150);
        }
        return "profile-cooldown." + task.getTpTask().name().toLowerCase(java.util.Locale.ROOT)
                + "." + normalized;
    }

    protected boolean stopBlockedGameProcess(DelayedTask task) {
        try {
            deviceBridge.forceStopApp(profile.getEmulatorNumber(), EmulatorController.GAME.getPackageName());
            return true;
        } catch (RuntimeException ex) {
            emitWarnTask(task, "Could not stop blocked game process before cooldown: " + ex.getMessage());
            return false;
        }
    }

    protected boolean releaseBlockedProfileSlot(DelayedTask task) {
        quitReleasedEmulator(task);
        try {
            releaseActiveSlotLease();
            return true;
        } catch (RuntimeException ex) {
            emitWarnTask(task, "Could not release emulator slot for cooldown: " + ex.getMessage());
            return false;
        }
    }

    protected void releaseEmulatorSlotLease() {
        deviceBridge.releaseEmulatorSlot(profile);
    }

    /** A same-emulator handoff keeps the device. Every other slot release quits it. */
    static boolean quitEmulatorOnSlotRelease(boolean sameEmulatorPeerTakingOver) {
        return !sameEmulatorPeerTakingOver;
    }

    protected void quitReleasedEmulator(DelayedTask task) {
        if (!quitEmulatorOnSlotRelease(false) || profile == null
                || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return;
        }
        try {
            deviceBridge.closeEmulator(profile.getEmulatorNumber());
            emitInfo("Closed emulator " + profile.getEmulatorNumber() + " because this profile released the slot.");
        } catch (RuntimeException ex) {
            String detail = "Could not close emulator " + profile.getEmulatorNumber()
                    + " after releasing the slot: " + ex.getMessage();
            if (task == null) {
                emitWarn(detail);
            } else {
                emitWarnTask(task, detail);
            }
        }
    }

    private void releaseSlotAndQuitEmulator() {
        quitReleasedEmulator(null);
        try {
            releaseActiveSlotLease();
        } catch (RuntimeException ex) {
            emitWarn("Could not release the emulator slot: " + ex.getMessage());
        }
    }

    final void releaseActiveSlotLease() {
        releaseEmulatorSlotLease();
        sessionOrigin = null;
        startupRequiredAfterRelease = true;
    }

    static void applyProfileCooldown(DelayedTask task, TaskQueueStatusData status, LocalDateTime retryAt) {
        task.setRecurring(true);
        task.reschedule(retryAt);
        status.setDelayUntil(retryAt);
        status.setPaused(true);
    }

    private void onReconnectNeeded(ProfileInReconnectStateException ex) {
        Long mins = profile.getReconnectionTime();
        if (mins != null && mins > 0) { emitInfo("Reconnect pause: " + mins + " min"); statusModel.setReconnectAt(mins); }
        else { emitError("No reconnect time configured"); attemptReconnect(); }
    }

    /**
     * Account is active elsewhere. Never tap Reconnect. Pause this profile (and
     * optionally every profile on the same emulator) until {@code retryAt}.
     */
    private void onLoggedInElsewhere(DelayedTask task, LoggedInElsewhereException elsewhere) {
        LocalDateTime retryAt = elsewhere.getRetryAt();
        emitErrorTask(task, "Logged in elsewhere: " + elsewhere.getMessage()
                + "; leaveEmulatorAlone=" + elsewhere.leaveEmulatorAlone()
                + "; retryAt=" + retryAt.format(TS_FMT)
                + (elsewhere.getEvidencePath().isBlank() ? "" : "; snapshot=" + elsewhere.getEvidencePath()));
        applyProfileCooldown(task, statusModel, retryAt);
        boolean gameStopped = stopBlockedGameProcess(task);
        boolean slotReleased = releaseBlockedProfileSlot(task);
        noteFinishedPass();
        emitInfoTask(task, "Logged-in-elsewhere resources settled: gameStopped=" + gameStopped
                + ", slotReleased=" + slotReleased
                + ", retryAt=" + retryAt.format(TS_FMT));
        if (elsewhere.leaveEmulatorAlone()) {
            pauseSiblingProfilesOnSameEmulator(retryAt);
        }
        broadcastStatus("LOGGED IN ELSEWHERE - retry " + retryAt.format(TS_FMT));
    }

    private void pauseSiblingProfilesOnSameEmulator(LocalDateTime until) {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return;
        }
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return;
        }
        String emulator = profile.getEmulatorNumber();
        int paused = 0;
        for (AccountDescriptor other : ProfileRosterCache.accounts()) {
            if (other == null || other.getId() == null || other.getId().equals(profile.getId())) {
                continue;
            }
            if (!Boolean.TRUE.equals(other.getEnabled())) {
                continue;
            }
            if (!emulator.equals(other.getEmulatorNumber())) {
                continue;
            }
            TaskQueue sibling = coordinator.getQueue(other.getId());
            if (sibling == null || !sibling.isActive()) {
                continue;
            }
            sibling.applyExternalLeaveAlone(until, "logged-in-elsewhere leave-alone");
            paused++;
        }
        emitInfo("Logged-in-elsewhere leave-alone paused " + paused
                + " sibling profile(s) on emulator " + emulator + " until " + until.format(TS_FMT));
    }

    /** Used when another profile on this emulator saw the conflict Tips dialog. */
    synchronized void applyExternalLeaveAlone(LocalDateTime until, String reason) {
        if (until == null) {
            return;
        }
        DelayedTask next = taskBacklog.peek();
        if (next != null && (next.getScheduled() == null || next.getScheduled().isBefore(until))) {
            next.reschedule(until);
            recordScheduleAdjustment(next);
        }
        statusModel.setDelayUntil(until);
        statusModel.setPaused(true);
        statusModel.setReconnectAt(until);
        emitInfo("Paused until " + until.format(TS_FMT) + " (" + reason + ")");
        broadcastStatus("LEAVE ALONE - retry " + until.format(TS_FMT));
    }

    private void attemptReconnect() {
        try {
            ImageSearchResultData r = deviceBridge.locatePattern(profile.getEmulatorNumber(), TemplatesEnum.GAME_HOME_RECONNECT, 90);
            if (r.isFound()) TapInteractionService.forController(deviceBridge, profile.getEmulatorNumber()).tapInside(r);
            enqueue(DelayedTaskRegistry.create(TpDailyTaskEnum.INITIALIZE, profile));
        } catch (Exception ex) { emitError("Reconnect error: " + ex.getMessage()); }
    }

    private void checkDailyMissionFollow(DelayedTask task) {
        if (!profile.getConfig(ConfigurationKeyEnum.DAILY_MISSION_AUTO_SCHEDULE_BOOL, Boolean.class) || !task.provideDailyMissionProgress()) return;
        TaskStateData s = TaskManagementService.shared().lookupTaskState(profile.getId(), TpDailyTaskEnum.DAILY_MISSIONS.getId());
        LocalDateTime next = (s != null) ? s.getNextExecutionTime() : null;
        if (s == null || next == null || next.isAfter(LocalDateTime.now())) pushDailyMissionsToNow();
    }

    private synchronized void pushDailyMissionsToNow() {
        DelayedTask ref = DelayedTaskRegistry.create(TpDailyTaskEnum.DAILY_MISSIONS, profile);
        DelayedTask existing = taskBacklog.stream().filter(ref::equals).findFirst().orElse(null);
        if (existing != null) { taskBacklog.remove(existing); existing.reschedule(LocalDateTime.now()); existing.setRecurring(true); taskBacklog.offer(existing); }
        else { ref.reschedule(LocalDateTime.now()); ref.setRecurring(false); taskBacklog.offer(ref); }
    }

    protected void handleIdleTransitions() {
        if (Thread.currentThread().isInterrupted()) return;
        if (statusModel.getLoopState().isExecutedTask()) return;
        if (runningContext != null) return;
        if (keepDeviceWhileTasksGather()) return;
        if (yieldCompletedVisit()) return;
        if (taskBacklog.isEmpty()) return;
        IdleBehaviorEnum idleBehavior = resolveIdleBehavior();
        if (!idleBehavior.requiresIdleTimeout()) {
            clearIdleHold();
            return;
        }
        int idleCap = resolvePositiveIdleLimit();
        statusModel.setIdleTimeLimit(idleCap);
        if (runningContext != null) return;
        if (!statusModel.isIdleTimeExceeded() && statusModel.checkIdleTimeExceeded()) {
            boolean keep = Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.KEEP_EMULATOR_OPEN_BOOL, Boolean.class));
            if (keep) { emitInfo("Idle exceeded - keeping device open per config"); markIdleUntilNextTurn(); return; }

            // Same-emulator siblings keep the device only for an overdue handoff
            // when no other emulator is already waiting for the global lease.
            if (trySameEmulatorHandoff()) {
                markIdleUntilNextTurn();
                return;
            }

            if (resolveIdleBehavior().involvesOsSleep()) {
                suspendDevice(statusModel.getDelayUntil(), releaseGlobalSlotOnIdleSuspend());
            } else {
                emitInfo("Idle exceeded. Closing this emulator and releasing the slot.");
                releaseSlotAndQuitEmulator();
                broadcastStatus("Idle till "
                        + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
                        .format(statusModel.getDelayUntil()));
            }
            markIdleUntilNextTurn();
        }
    }

    /**
     * A visit is finished when nothing is due. Another profile on this same
     * emulator keeps the device for a character switch. Every other release
     * quits the emulator so unused instances do not stay running.
     */
    private boolean yieldCompletedVisit() {
        if (statusModel.isIdleTimeExceeded()) return false;
        if (!ProfilePassPolicy.yieldSlot(false, hasDueWork(), anotherEnabledProfile())) return false;
        if (keepDeviceForOwnNextTask()) return false;
        keepingDeviceForOwnTask = false;
        if (!trySameEmulatorHandoff()) {
            emitInfo("Profile pass complete. Closing this emulator and releasing the slot.");
            releaseSlotAndQuitEmulator();
            noteFinishedPass();
        }
        markIdleUntilNextTurn();
        return true;
    }

    /**
     * Closing the emulator while tasks gather would trade a sign-in for a full start. So a finished
     * visit stays signed in, and runs its own tasks as they come due, until another profile is ready.
     * It still ends when nothing on this emulator comes up within the wait.
     */
    private boolean keepDeviceWhileTasksGather() {
        Duration wait = switchWait();
        if (wait.isZero() || requiresSlotAcquisition(sessionOrigin) || statusModel.isIdleTimeExceeded()
                || hasDueWork() || deviceIsWanted()) {
            keepingDeviceWhileTasksGather = false;
            return false;
        }
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime horizon = now.plus(wait.compareTo(ProfilePassPolicy.DEVICE_REUSE_WINDOW) > 0
                ? wait : ProfilePassPolicy.DEVICE_REUSE_WINDOW);
        boolean workComing = peekEarliestTaskDueBy(horizon).isPresent()
                || sameEmulatorPeerQueues().anyMatch(peer -> peer.isReadyForTurnBy(horizon));
        if (workComing && !keepingDeviceWhileTasksGather) {
            emitInfo("Pass complete. Staying signed in for up to " + wait.toMinutes()
                    + " min while tasks gather on the other profiles.");
        }
        keepingDeviceWhileTasksGather = workComing;
        return workComing;
    }

    /** True when another profile is ready for the emulator or for the global slot. */
    private boolean deviceIsWanted() {
        return findPriorityBearClaimPeer().isPresent()
                || findBestOverduePeerOnSameEmulator().isPresent()
                || otherEmulatorDemand();
    }

    private Stream<TaskQueue> sameEmulatorPeerQueues() {
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null || profile == null || profile.getEmulatorNumber() == null
                || profile.getEmulatorNumber().isBlank()) {
            return Stream.empty();
        }
        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .filter(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()))
                .map(other -> coordinator.getQueue(other.getId()))
                .filter(queue -> queue != null && queue.canTakeTurn());
    }

    /**
     * The configured idle minutes are one turn. After that, a cooldown task is
     * skipped and this profile goes to the back of the queue so another profile
     * can start. A profile alone still waits out its own idle window.
     */
    private boolean yieldExpiredTurn() {
        if (runningContext != null || statusModel.isIdleTimeExceeded()) {
            return false;
        }
        if (Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.KEEP_EMULATOR_OPEN_BOOL, Boolean.class))) {
            return false;
        }
        int limit = resolvePositiveIdleLimit();
        if (!ProfileTurnPolicy.endTurn(anotherEnabledProfile(), sessionOrigin, LocalDateTime.now(), limit)) {
            return false;
        }
        if (!switchWait().isZero() && !deviceIsWanted()) {
            return false;
        }
        deferNextTaskForTurn(limit, LocalDateTime.now());
        emitInfo("Turn limit (" + limit
                + " min) reached. Moving this profile to the queue until its next turn.");
        return handOffVisit();
    }

    private boolean handOffVisit() {
        if (!trySameEmulatorHandoff()) {
            emitInfo("Closing this emulator and releasing the slot.");
            releaseSlotAndQuitEmulator();
            noteFinishedPass();
        }
        markIdleUntilNextTurn();
        return true;
    }

    private boolean keepDeviceForOwnNextTask() {
        LocalDateTime now = LocalDateTime.now();
        Optional<OverdueRunnableSnapshot> own = peekEarliestTaskDueBy(now.plus(ProfilePassPolicy.DEVICE_REUSE_WINDOW));
        if (own.isEmpty()) {
            return false;
        }
        boolean overduePeer = findPriorityBearClaimPeer().isPresent()
                || findBestOverduePeerOnSameEmulator().isPresent();
        LocalDateTime peerAt = findEarliestDueSoonPeerOnSameEmulator(now)
                .map(candidate -> candidate.overdue().scheduledAt())
                .orElse(null);
        LocalDateTime ownAt = own.get().scheduledAt();
        if (!ProfilePassPolicy.keepDeviceForOwnTask(ownAt, peerAt, overduePeer, otherEmulatorDemand(), now)) {
            return false;
        }
        if (!keepingDeviceForOwnTask) {
            keepingDeviceForOwnTask = true;
            emitInfo("Pass complete, but " + own.get().taskName() + " is due in "
                    + Math.max(0, Duration.between(now, ownAt).getSeconds())
                    + "s. Keeping the emulator open instead of closing and relaunching it.");
        }
        return true;
    }

    /**
     * Same-emulator siblings and their queued waiters on other emulators decide whether one
     * emulator may keep the global lease. Overridable so tests can supply that demand.
     */
    protected boolean otherEmulatorDemand() {
        return EmulatorSlotFairness.otherEmulatorDemand(
                otherEmulatorsAreWaiting(), otherEmulatorsHaveDueWork());
    }

    private boolean otherEmulatorsAreWaiting() {
        return !BearTrapOutsideHours.visitOpen(profile)
                && deviceBridge.hasWaitingProfilesOnOtherEmulators(profile.getEmulatorNumber());
    }

    /**
     * Hands the device to an overdue same-emulator sibling only when no other
     * emulator already needs the global lease. Demand includes queued waiters
     * and profiles with due work that have not acquired a slot yet. Otherwise
     * the donor must free {@code MAX_RUNNING} capacity so those profiles can run.
     * Priority Bear Trap claimants bypass that fairness gate so the trap slot
     * is not missed while other emulators still have ordinary due work.
     */
    private boolean trySameEmulatorHandoff() {
        if (!hasEnabledSiblingOnSameEmulator()) {
            return false;
        }
        Optional<PeerSwitchCandidate> priorityBear = findPriorityBearClaimPeer();
        if (priorityBear.isPresent()) {
            handoverSlotToPeer(priorityBear.get());
            return true;
        }
        Optional<PeerSwitchCandidate> peerCandidate = findBestOverduePeerOnSameEmulator();
        boolean peerDueSoon = false;
        if (peerCandidate.isEmpty()) {
            peerCandidate = findEarliestDueSoonPeerOnSameEmulator(LocalDateTime.now());
            peerDueSoon = peerCandidate.isPresent();
        }
        boolean otherEmulatorWaiters = otherEmulatorsAreWaiting();
        boolean dueWorkOnOtherEmulators = otherEmulatorsHaveDueWork();
        boolean otherEmulatorDemand = EmulatorSlotFairness.otherEmulatorDemand(
                otherEmulatorWaiters, dueWorkOnOtherEmulators);
        if (!EmulatorSlotFairness.allowSameEmulatorHandoff(
                peerCandidate.isPresent(), otherEmulatorDemand)) {
            if (peerCandidate.isPresent() && otherEmulatorDemand) {
                String reason = otherEmulatorWaiters
                        ? "waiting profiles on other emulators"
                        : "due work on other emulators";
                emitInfo("Idle exceeded - releasing the global slot for " + reason
                        + " instead of handing off to '" + peerCandidate.get().account().getName() + "'.");
            }
            return false;
        }
        handoverSlotToPeer(peerCandidate.get(), peerDueSoon);
        return true;
    }

    /**
     * Between tasks, free the device for a same-emulator sibling whose priority
     * Bear Trap window has started. Does not interrupt a task already running.
     */
    private boolean yieldToPriorityBearPeer() {
        if (runningContext != null) {
            return false;
        }
        if (BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile)) {
            return false;
        }
        Optional<PeerSwitchCandidate> peer = findPriorityBearClaimPeer();
        if (peer.isEmpty()) {
            return false;
        }
        emitInfo("Priority Bear Trap needs this emulator - yielding to profile '"
                + peer.get().account().getName() + "'.");
        handoverSlotToPeer(peer.get());
        markIdleUntilNextTurn();
        return true;
    }

    private Optional<PeerSwitchCandidate> findPriorityBearClaimPeer() {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return Optional.empty();
        }
        if (BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile)) {
            return Optional.empty();
        }

        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return Optional.empty();
        }

        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .filter(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()))
                .filter(BearTrapParticipationSchedule::shouldClaimEmulatorNow)
                .map(other -> {
                    TaskQueue q = coordinator.getQueue(other.getId());
                    if (q == null || !q.canTakeTurn()) {
                        return null;
                    }
                    OverdueRunnableSnapshot snapshot = q.peekMostRelevantOverdueRunnableTask()
                            .orElseGet(() -> new OverdueRunnableSnapshot(
                                    TpDailyTaskEnum.BEAR_TRAP.name(),
                                    TpDailyTaskEnum.BEAR_TRAP,
                                    BearTrapParticipationSchedule.URGENT_TASK_PRIORITY,
                                    0L,
                                    LocalDateTime.now()));
                    return new PeerSwitchCandidate(other, q, snapshot);
                })
                .filter(Objects::nonNull)
                .max(Comparator
                        .comparingInt((PeerSwitchCandidate c) -> c.overdue().taskPriority())
                        .thenComparingLong(c -> c.account().getPriority())
                        .thenComparingLong(c -> c.overdue().overdueSeconds()));
    }

    private void noteFinishedPass() {
        if (profile != null && profile.getId() != null) {
            EmulatorRotations.forEmulator(profile.getEmulatorNumber()).finishedPass(profile.getId());
        }
    }

    private boolean requeueIdleProfile() {
        if (!requiresSlotAcquisition(sessionOrigin) || !anotherEnabledProfile()) {
            return false;
        }
        if (idleSince == null) {
            idleSince = LocalDateTime.now();
            return false;
        }
        return ProfileTurnPolicy.requeueIdleProfile(
                true, false, idleSince, LocalDateTime.now(), resolvePositiveIdleLimit());
    }

    private void markIdleUntilNextTurn() {
        statusModel.setIdleTimeExceeded(true);
        if (idleSince == null) {
            idleSince = LocalDateTime.now();
        }
    }

    private void clearIdleHold() {
        statusModel.setIdleTimeExceeded(false);
        idleSince = null;
    }

    /**
     * Leaves an overdue task due so the next turn runs it. Pushes a short
     * cooldown out to the turn limit and records that schedule.
     */
    synchronized void deferNextTaskForTurn(int limitMinutes, LocalDateTime now) {
        DelayedTask next = taskBacklog.peek();
        // The trap opens at a fixed time, so its arrival must not slide by a turn.
        if (next == null || now == null || next.getTpTask() == TpDailyTaskEnum.BEAR_TRAP) {
            return;
        }
        LocalDateTime revised = ProfileTurnPolicy.rescheduleSkippedTask(next.getScheduled(), now, limitMinutes);
        if (revised == null || revised.equals(next.getScheduled())) {
            emitInfo("Skipping " + next.getTaskName()
                    + " until this profile's next turn"
                    + (revised == null ? "" : " at " + revised.format(TS_FMT)) + ".");
            return;
        }
        taskBacklog.remove(next);
        next.reschedule(revised);
        taskBacklog.offer(next);
        recordScheduleAdjustment(next);
        emitInfo("Rescheduled " + next.getTaskName() + " to " + revised.format(TS_FMT)
                + " so this profile can wait for its next turn.");
    }

    private synchronized boolean hasDueWork() {
        DelayedTask next = taskBacklog.peek();
        return next != null && next.getDelay(TimeUnit.MILLISECONDS) <= 0;
    }

    boolean waitingForAnotherProfile() {
        if (profile == null || profile.getId() == null) {
            return false;
        }
        Optional<Long> bearTurn = BearTrapTurns.holder(profile.getEmulatorNumber());
        if (bearTurn.isEmpty() && BearTrapTurns.sharesSlots(profile.getEmulatorNumber())) {
            return requiresSlotAcquisition(sessionOrigin);
        }
        if (bearTurn.isPresent()) {
            // An account that still holds the device must go on to hand it over.
            return requiresSlotAcquisition(sessionOrigin) && !bearTurn.get().equals(profile.getId());
        }
        ProfileRotation rotation = EmulatorRotations.forEmulator(profile.getEmulatorNumber());
        boolean allowed = rotation.mayTakeSlot(profile.getId(), otherProfilesWithDueWork());
        if (!allowed) {
            SlotUrgency urgency = slotUrgency.current();
            if (urgency.urgent()) {
                // Reopening the pass lets this visit finish even after its grant used up the allowance.
                rotation.reopenPass(profile.getId());
                allowed = true;
                emitInfo("Not waiting for the other profiles on this emulator: " + urgency.label() + " is urgent.");
            }
        }
        if (!allowed && !reportedTurnWait) {
            reportedTurnWait = true;
            emitInfo("Finished tasks. Waiting for the other profiles to run before using the emulator again.");
        }
        if (allowed) {
            reportedTurnWait = false;
        }
        return !allowed;
    }

    private java.util.Set<Long> otherProfilesWithDueWork() {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return java.util.Set.of();
        }
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return java.util.Set.of();
        }
        java.util.Set<Long> due = new java.util.HashSet<>();
        for (AccountDescriptor other : ProfileRosterCache.accounts()) {
            if (other == null || other.getId() == null || other.getId().equals(profile.getId())) {
                continue;
            }
            if (!Boolean.TRUE.equals(other.getEnabled())) {
                continue;
            }
            if (!profile.getEmulatorNumber().equals(other.getEmulatorNumber())) {
                continue;
            }
            TaskQueue queue = coordinator.getQueue(other.getId());
            if (queue == null || !queue.canTakeTurn()) {
                continue;
            }
            if (queue.passStillOpen()) {
                due.add(other.getId());
            }
        }
        return due;
    }

    /**
     * True when an enabled profile on a different emulator still has due work
     * (or an open pass). Used so same-emulator handoff yields even before that
     * profile has joined the global wait queue. A Bear Trap visit outside the active hours
     * neither takes a slot of the limit nor frees one.
     */
    private boolean otherEmulatorsHaveDueWork() {
        if (BearTrapOutsideHours.visitOpen(profile)) {
            return false;
        }
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return false;
        }
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return false;
        }
        for (AccountDescriptor other : ProfileRosterCache.accounts()) {
            if (other == null || other.getId() == null || other.getId().equals(profile.getId())) {
                continue;
            }
            if (!Boolean.TRUE.equals(other.getEnabled())) {
                continue;
            }
            if (profile.getEmulatorNumber().equals(other.getEmulatorNumber())) {
                continue;
            }
            TaskQueue queue = coordinator.getQueue(other.getId());
            if (queue == null || !queue.canTakeTurn()) {
                continue;
            }
            if (queue.needsGlobalSlot() && !BearTrapOutsideHours.visitOpen(other)) {
                return true;
            }
        }
        return false;
    }

    private boolean anotherEnabledProfile() {
        if (profile == null || profile.getId() == null) return false;
        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && Boolean.TRUE.equals(other.getEnabled()))
                .anyMatch(other -> other.getId() != null && !other.getId().equals(profile.getId()));
    }

    /**
     * Idle suspend must free the global {@code MAX_RUNNING_EMULATORS} lease.
     * Holding it after a profile has no due work monopolizes one of many emulators
     * when soft-failed tasks previously kept a short retry horizon.
     */
    static boolean releaseGlobalSlotOnIdleSuspend() {
        return true;
    }

    private Optional<PeerSwitchCandidate> findBestOverduePeerOnSameEmulator() {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return Optional.empty();
        }

        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return Optional.empty();
        }

        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .filter(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()))
                .map(other -> {
                    TaskQueue q = coordinator.getQueue(other.getId());
                    if (q == null || !q.canTakeTurn()) {
                        return null;
                    }
                    if (!q.isReadyForTurn()) {
                        return null;
                    }
                    Optional<OverdueRunnableSnapshot> snapshot = q.peekMostRelevantOverdueRunnableTask();
                    return snapshot.map(value -> new PeerSwitchCandidate(other, q, value)).orElse(null);
                })
                .filter(Objects::nonNull)
                .max(Comparator
                        .comparingInt((PeerSwitchCandidate c) -> c.overdue().taskPriority())
                        .thenComparingLong(c -> c.account().getPriority())
                        .thenComparingLong(c -> c.overdue().overdueSeconds()));
    }

    private Optional<PeerSwitchCandidate> findEarliestDueSoonPeerOnSameEmulator(LocalDateTime now) {
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return Optional.empty();
        }
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        if (coordinator == null) {
            return Optional.empty();
        }
        LocalDateTime horizon = now.plus(ProfilePassPolicy.DEVICE_REUSE_WINDOW);
        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .filter(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()))
                .map(other -> {
                    TaskQueue q = coordinator.getQueue(other.getId());
                    if (q == null || !q.canTakeTurn()) {
                        return null;
                    }
                    if (!q.isReadyForTurnBy(horizon)) {
                        return null;
                    }
                    return q.peekEarliestTaskDueBy(horizon)
                            .map(value -> new PeerSwitchCandidate(other, q, value))
                            .orElse(null);
                })
                .filter(Objects::nonNull)
                .min(Comparator.comparing((PeerSwitchCandidate c) -> c.overdue().scheduledAt()));
    }

    private boolean hasEnabledSiblingOnSameEmulator() {
        // Changed by pernerch | Date: 2026-07-02 | Why: explicit sibling detection guard for
        // no-impact behavior in single-profile-per-emulator environments.
        if (profile == null || profile.getEmulatorNumber() == null || profile.getEmulatorNumber().isBlank()) {
            return false;
        }

        return ProfileRosterCache.accounts().stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(profile.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .anyMatch(other -> profile.getEmulatorNumber().equals(other.getEmulatorNumber()));
    }

    private void handoverSlotToPeer(PeerSwitchCandidate candidate) {
        handoverSlotToPeer(candidate, false);
    }

    private void handoverSlotToPeer(PeerSwitchCandidate candidate, boolean dueSoon) {
        String emulator = profile != null ? profile.getEmulatorNumber() : null;
        Long peerId = candidate.account() != null ? candidate.account().getId() : null;
        if (profile != null && profile.getId() != null) {
            ProfileRotation rotation = EmulatorRotations.forEmulator(emulator);
            rotation.finishedPass(profile.getId());
            if (peerId != null) {
                // Peer may already be marked finished from an earlier pass on this
                // emulator. Reopen so the donor keeps waiting until that peer runs.
                rotation.reopenPass(peerId);
            }
            reportedTurnWait = false;
        }
        OverdueRunnableSnapshot overdue = candidate.overdue();
        if (dueSoon) {
            emitInfo(String.format(
                    "Handing emulator slot to profile '%s' instead of closing it: %s is due in %ds",
                    candidate.account().getName(),
                    overdue.taskName(),
                    Math.max(0, Duration.between(LocalDateTime.now(), overdue.scheduledAt()).getSeconds())));
        } else {
            emitInfo(String.format(
                    "Idle exceeded - handing emulator slot to profile '%s' (task=%s, taskPriority=%d, profilePriority=%d, overdue=%ds)",
                    candidate.account().getName(),
                    overdue.taskType(),
                    overdue.taskPriority(),
                    candidate.account().getPriority(),
                    overdue.overdueSeconds()));
        }

        try {
            // Reserve before release so the freed lease cannot launch another emulator.
            deviceBridge.reserveHandoff(emulator, peerId);
            releaseEmulatorSlotLeaseWithoutCooldown();
            sessionOrigin = null;
            startupRequiredAfterRelease = true;
        } catch (Exception ex) {
            deviceBridge.clearHandoffReservation(emulator);
            emitWarn("Slot handover warning: " + ex.getMessage());
        }

        candidate.queue().runNow(TpDailyTaskEnum.INITIALIZE, false);
        candidate.queue().resume();
    }

    protected void releaseEmulatorSlotLeaseWithoutCooldown() {
        deviceBridge.releaseEmulatorSlot(profile, false);
    }

    private record PeerSwitchCandidate(AccountDescriptor account,
                                       TaskQueue queue,
                                       OverdueRunnableSnapshot overdue) {
    }

    public record OverdueRunnableSnapshot(String taskName,
                                          TpDailyTaskEnum taskType,
                                          int taskPriority,
                                          long overdueSeconds,
                                          LocalDateTime scheduledAt) {
    }

    private void suspendDevice(LocalDateTime until, boolean freeSlot) {
        IdleBehaviorEnum policy = resolveIdleBehavior();
        if (policy == IdleBehaviorEnum.SEND_TO_BACKGROUND) {
            if (freeSlot) {
                emitInfo("Idle released the slot. Closing the emulator until " + until);
                releaseSlotAndQuitEmulator();
            } else {
                deviceBridge.sendGameToBackground(profile.getEmulatorNumber());
                emitInfo("Device sent to background until " + until);
            }
        } else if (policy == IdleBehaviorEnum.PC_SLEEP) {
            triggerPcSleep(until);
        } else {
            deviceBridge.closeEmulator(profile.getEmulatorNumber());
            emitInfo("Device closed until " + until);
            releaseActiveSlotLease();
        }
        broadcastStatus("Idle till " + DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss").format(until));
    }

    private boolean enforceSessionCap() {
        if (runningContext != null || sessionOrigin == null) return false;
        if (!resolveIdleBehavior().requiresIdleTimeout()) return false;
        Map<String,String> cfg = ConfigService.obtain().loadGlobalSettings();
        boolean on = Boolean.parseBoolean(Optional.ofNullable(cfg)
                .map(c -> c.get(ConfigurationKeyEnum.PROFILE_MAX_ACTIVE_TIME_ENABLED_BOOL.name()))
                .orElse(ConfigurationKeyEnum.PROFILE_MAX_ACTIVE_TIME_ENABLED_BOOL.getDefaultValue()));
        if (!on) return false;
        long active = ProfileRosterCache.accounts().stream().filter(p -> Boolean.TRUE.equals(p.getEnabled())).count();
        if (active <= 1) return false;
        int cap = Math.max(1, Optional.ofNullable(cfg)
                .map(c -> c.get(ConfigurationKeyEnum.PROFILE_MAX_ACTIVE_TIME_MINUTES_INT.name())).map(Integer::parseInt)
                .orElse(Integer.parseInt(ConfigurationKeyEnum.PROFILE_MAX_ACTIVE_TIME_MINUTES_INT.getDefaultValue())));
        if (LocalDateTime.now().isBefore(sessionOrigin.plusMinutes(cap))) return false;
        emitInfo("Max session time (" + cap + " min) reached - forcing idle");
        suspendDevice(statusModel.getDelayUntil(), true);
        markIdleUntilNextTurn();
        return true;
    }

    private IdleBehaviorEnum resolveIdleBehavior() {
        return IdleBehaviorEnum.fromString(
                Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                        .map(c -> c.getOrDefault(ConfigurationKeyEnum.IDLE_BEHAVIOR_STRING.name(),
                                ConfigurationKeyEnum.IDLE_BEHAVIOR_STRING.getDefaultValue()))
                        .orElse(ConfigurationKeyEnum.IDLE_BEHAVIOR_STRING.getDefaultValue()));
    }

    private int resolvePositiveIdleLimit() {
        int configured = Optional.ofNullable(ConfigService.obtain().loadGlobalSettings())
                .map(c -> c.get(ConfigurationKeyEnum.MAX_IDLE_TIME_INT.name()))
                .map(TaskQueue::parseInteger)
                .orElse(Integer.parseInt(ConfigurationKeyEnum.MAX_IDLE_TIME_INT.getDefaultValue()));
        return configured > 0
                ? configured
                : Integer.parseInt(ConfigurationKeyEnum.MAX_IDLE_TIME_INT.getDefaultValue());
    }

    private static Integer parseInteger(String value) {
        try {
            return Integer.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    protected void acquireSlot() {
        broadcastStatus("Waiting for device slot");
        try {
            QueuePositionListener cb = (t, pos) -> broadcastStatus("Queue position: " + pos);
            deviceBridge.adquireEmulatorSlot(profile, cb, slotUrgency);
            markSlotAcquired();
        } catch (InterruptedException ie) {
            // Normal when the queue stops or shuts down while blocked on the slot.
            emitInfo("Interrupted waiting for slot");
            Thread.currentThread().interrupt();
        }
    }

    protected final void markSlotAcquired() {
        sessionOrigin = LocalDateTime.now();
    }

    final void noteSessionStarted(LocalDateTime started) {
        sessionOrigin = started;
    }

    private void onPausedTick() {
        if (!statusModel.isUserPaused() && statusModel.getDelayUntil().isBefore(LocalDateTime.now())) {
            boolean reconnect = statusModel.needsReconnect();
            if (reconnect) statusModel.setNeedsReconnect(false);
            broadcastStatus(reconnect ? "RESUMING AFTER PAUSE" : "RESUMING");
            profileCooldownStatus = null;
            statusModel.setPaused(false);
            if (waitingForAnotherProfile()) {
                return;
            }
            if (requiresSlotAcquisition(sessionOrigin)) acquireSlot();
            if (reconnect) attemptReconnect();
            return;
        }
        String cooldownStatus = profileCooldownStatus;
        broadcastStatus(cooldownStatus != null ? cooldownStatus : "PAUSED");
        if (cooldownStatus == null && LocalDateTime.now().getSecond() % 10 == 0) emitInfo("Queue paused");
        sleepPausedTick();
    }

    protected void sleepPausedTick() {
        try {
            Thread.sleep(1000);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    static boolean requiresSlotAcquisition(LocalDateTime sessionOrigin) {
        return sessionOrigin == null;
    }

    static boolean shouldHandleIdleTransitions(TaskQueueStatusData status) {
        return !status.isPaused();
    }

    String getProfileCooldownStatus() {
        return profileCooldownStatus;
    }

    private void triggerPcSleep(LocalDateTime wakeAt) {
        try {
            deviceBridge.closeEmulator(profile.getEmulatorNumber());
            releaseActiveSlotLease();
            LocalDateTime wake = wakeAt.minusMinutes(1);
            if (wake.isBefore(LocalDateTime.now())) wake = LocalDateTime.now().plusMinutes(1);
            String tm = DateTimeFormatter.ofPattern("HH:mm").format(wake);
            String dt = DateTimeFormatter.ofPattern("MM/dd/yyyy").format(wake);
            WorkspacePaths workspace = WorkspacePaths.current();
            java.nio.file.Path runtimeCache = workspace.cache().resolve("runtime");
            java.nio.file.Files.createDirectories(runtimeCache);
            String taskCommand = resolveAutostartCommand(workspace, runtimeCache);
            String scheduledTaskName = "Frostguard_AutoStart_"
                    + Integer.toUnsignedString(workspace.root().toString().hashCode(), 36);
            new ProcessBuilder("schtasks","/create","/TN",scheduledTaskName,"/TR",
                    taskCommand,
                    "/SC","ONCE","/ST",tm,"/SD",dt,"/RL","HIGHEST","/F")
                    .redirectErrorStream(true).start().waitFor();
            java.nio.file.Path ws = runtimeCache.resolve("fg_wake.ps1");
            java.nio.file.Files.writeString(ws,
                    "$s=New-ScheduledTaskSettingsSet -WakeToRun -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -StartWhenAvailable -Priority 1\n"+
                    "Set-ScheduledTask -TaskName '" + scheduledTaskName + "' -Settings $s\n");
            new ProcessBuilder("powershell.exe","-NoProfile","-ExecutionPolicy","Bypass","-File",ws.toString())
                    .redirectErrorStream(true).start().waitFor();
            java.nio.file.Path ss = runtimeCache.resolve("fg_sleep.ps1");
            java.nio.file.Files.writeString(ss,
                    "Start-Sleep -Seconds 2\nAdd-Type -AssemblyName System.Windows.Forms\n"+
                    "[System.Windows.Forms.Application]::SetSuspendState('Suspend',$false,$false)\n");
            new ProcessBuilder("powershell.exe","-NoProfile","-ExecutionPolicy","Bypass","-File",ss.toString()).start();
            System.exit(0);
        } catch (Exception ex) { emitError("PC sleep scheduling error: " + ex.getMessage()); }
    }

    private String resolveDesktopJarForAutostart() throws java.io.IOException {
        return resolveDesktopJarForAutostart(java.nio.file.Path.of(System.getProperty("user.dir")));
    }

    private String resolveAutostartCommand(WorkspacePaths workspace, java.nio.file.Path runtimeCache)
            throws java.io.IOException {
        String nativeLauncher = packagedApplicationLauncher();
        if (!nativeLauncher.isBlank()) {
            java.nio.file.Path launcher = java.nio.file.Path.of(nativeLauncher).toAbsolutePath().normalize();
            if (java.nio.file.Files.isRegularFile(launcher)) {
                java.nio.file.Path wrapper = runtimeCache.resolve("frostguard-autostart.cmd");
                java.nio.file.Files.writeString(wrapper,
                        nativeAutostartLauncherContent(launcher, workspace));
                return "\"" + wrapper + "\"";
            }
        }
        String jar = resolveDesktopJarForAutostart();
        return "javaw.exe -D" + WorkspacePaths.WORKSPACE_PROPERTY + "=\"" + workspace.root()
                + "\" -D" + WorkspacePaths.CHANNEL_PROPERTY + "=" + workspace.channel().directoryName()
                + " -jar \"" + jar + "\" --autostart";
    }

    static String packagedApplicationLauncher() {
        String configured = System.getProperty(APP_LAUNCHER_PROPERTY, "").trim();
        return configured.isBlank() ? System.getProperty("jpackage.app-path", "").trim() : configured;
    }

    static String nativeAutostartLauncherContent(java.nio.file.Path launcher, WorkspacePaths workspace) {
        return "@echo off\r\n"
                + "setlocal DisableDelayedExpansion\r\n"
                + "set \"FROSTGUARD_WORKSPACE=" + escapeBatchValue(workspace.root().toString()) + "\"\r\n"
                + "set \"FROSTGUARD_CHANNEL=" + workspace.channel().directoryName() + "\"\r\n"
                + "start \"\" \"" + escapeBatchValue(launcher.toString()) + "\" --autostart\r\n";
    }

    private static String escapeBatchValue(String value) {
        return value.replace("^", "^^").replace("%", "%%");
    }

    static String resolveDesktopJarForAutostart(java.nio.file.Path workingDirectory)
            throws java.io.IOException {
        for (java.nio.file.Path directory : List.of(
                workingDirectory,
                workingDirectory.resolve("modules").resolve("desktop").resolve("target"))) {
            if (!java.nio.file.Files.isDirectory(directory)) {
                continue;
            }
            try (var files = java.nio.file.Files.list(directory)) {
                Optional<java.nio.file.Path> jar = files
                        .filter(java.nio.file.Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().startsWith("frostguard-desktop-"))
                        .filter(path -> path.getFileName().toString().endsWith(".jar"))
                        .max(Comparator.comparing(path -> path.getFileName().toString()));
                if (jar.isPresent()) {
                    return jar.get().toAbsolutePath().toString();
                }
            }
        }
        throw new java.io.IOException("Could not locate the Frostguard desktop JAR for autostart");
    }

    private String formatCountdown(LocalDateTime target) {
        Duration d = Duration.between(LocalDateTime.now(), target);
        return String.format("%02d:%02d:%02d", d.toHours(), d.toMinutesPart(), d.toSecondsPart());
    }

    // ---- logging -----------------------------------------------------------
    private void emitInfo(String msg)                        { logger.info("{} - {}", profile.getName(), msg);  LoggingService.obtain().emit(TpMessageSeverityEnum.INFO,    "TaskQueue", profile.getName(), msg); }
    private void emitInfoTask(DelayedTask t, String msg)     { logger.info("{} - {}", profile.getName(), msg);  LoggingService.obtain().emit(TpMessageSeverityEnum.INFO,    t.getTaskName(), profile.getName(), msg); }
    private void emitWarn(String msg)                        { logger.warn("{} - {}", profile.getName(), msg);  LoggingService.obtain().emit(TpMessageSeverityEnum.WARNING, "TaskQueue", profile.getName(), msg); }
    @SuppressWarnings("unused")
    private void emitWarnTask(DelayedTask t, String msg)     { logger.warn("{} - {}", profile.getName(), msg);  LoggingService.obtain().emit(TpMessageSeverityEnum.WARNING, t.getTaskName(), profile.getName(), msg); }
    private void emitError(String msg)                       { logger.error("{} - {}", profile.getName(), msg); LoggingService.obtain().emit(TpMessageSeverityEnum.ERROR,   "TaskQueue", profile.getName(), msg); }
    private void emitErrorTask(DelayedTask t, String msg)    { logger.error("{} - {}", profile.getName(), msg); LoggingService.obtain().emit(TpMessageSeverityEnum.ERROR,   t.getTaskName(), profile.getName(), msg); }
    private void broadcastStatus(String s)                   { ProfileService.obtain().broadcastStatusChange(new ProfileStatusData(profile.getId(), s)); }
}
