package dev.frostguard.tasks.combat;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.FormationSlots;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.error.StopExecutionException;
import dev.frostguard.engine.error.TaskPreemptedException;
import dev.frostguard.engine.helper.BearTrapHelper;
import dev.frostguard.engine.helper.TaskListPanel;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.combat.arrows.TrapArrowScreen;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.BearTrapParticipationSchedule;
import dev.frostguard.engine.schedule.BearTrapChoices;
import dev.frostguard.engine.schedule.BearTrapTurns;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.engine.service.BotOcrEngine;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.Optional;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.*;
import static dev.frostguard.api.configs.TemplatesEnum.*;

public class BearTrapRoutine extends DelayedTask {

private final AtomicBoolean ownRallyActive = new AtomicBoolean(false);

private ScheduledExecutorService rallyScheduler;

private ScheduledFuture<?> rallyResetTask;

private List<Integer> joinFlags = new ArrayList<>();

private int currentJoinFlagIndex = 0;

private ResilientOcrExecutor<Duration> durationHelper;

private static final int TRAP_DURATION_MINUTES_VALUE = 30;

private static final int TRAP_ACTIVATION_OFFSET_MINUTES_VALUE = 30;

private static final int STATUS_LOG_INTERVAL_VALUE = 10;

private static final int OWN_RALLY_MIN_REMAINING_SECONDS_VALUE = 360;

private static final int RALLY_DURATION_BASE_MINUTES_VALUE = 5;

private static final int RALLY_DURATION_BUFFER_SECONDS_VALUE = 3;

private static final int RALLY_RETURN_BUFFER_MINUTES_VALUE = 5;

private static final int MAX_GATHER_RECALL_ATTEMPTS_LIMIT = 120;

private static final int MARCH_TIME_OCR_MAX_RETRIES_MS = 5;

private static final int TEMPLATE_SEARCH_RETRIES_VALUE = 3;

private static final int TEMPLATE_SEARCH_RETRIES_EXTENDED_VALUE = 5;

private static final int TEMPLATE_SEARCH_RETRIES_MAX_VALUE = 10;

private static final PointData ALLIANCE_BUTTON_TL_VALUE = new PointData(493, 1187);

private static final PointData ALLIANCE_BUTTON_BR_VALUE = new PointData(561, 1240);

private static final PointData SPECIAL_BUILDINGS_BUTTON_TL_VALUE = new PointData(460, 110);

private static final PointData SPECIAL_BUILDINGS_BUTTON_BR_VALUE = new PointData(560, 130);

private static final PointData BEAR_CENTER_POINT_VALUE = new PointData(370, 507);

static final SearchConfig RALLY_BUTTON_SEARCH = SearchConfig.builder()
        .withThreshold(80)
        .withArea(CommonGameAreas.BEAR_RALLY_BUTTON_AREA)
        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_MAX_VALUE)
        .build();

private static final PointData PET_RAZORBACK_TL_VALUE = new PointData(100, 410);

private static final PointData PET_RAZORBACK_BR_VALUE = new PointData(160, 460);

private static final PointData PET_QUICK_USE_BUTTON_TL_VALUE = new PointData(120, 1070);

private static final PointData PET_QUICK_USE_BUTTON_BR_VALUE = new PointData(280, 1100);

private static final PointData PET_USE_BUTTON_TL_VALUE = new PointData(460, 800);

private static final PointData PET_USE_BUTTON_BR_VALUE = new PointData(550, 830);

private static final PointData AUTOJOIN_BUTTON_TL_VALUE = new PointData(260, 1200);

private static final PointData AUTOJOIN_BUTTON_BR_VALUE = new PointData(450, 1240);

private static final PointData AUTOJOIN_STOP_BUTTON_TL_VALUE = new PointData(120, 1070);

private static final PointData AUTOJOIN_STOP_BUTTON_BR_VALUE = new PointData(240, 1110);

private static final PointData RECALL_CONFIRM_BUTTON_TL_VALUE = new PointData(446, 780);

private static final PointData RECALL_CONFIRM_BUTTON_BR_VALUE = new PointData(578, 800);

private static final PointData MARCH_TIME_OCR_TL_MS = new PointData(504, 1134);

private static final PointData MARCH_TIME_OCR_BR_MS = new PointData(622, 1162);

private static final PointData FREE_MARCHES_OCR_TL_VALUE = new PointData(195, 224);

private static final PointData FREE_MARCHES_OCR_BR_VALUE = new PointData(248, 252);

private static final int JOIN_PLUS_GREEN_PIXEL_MIN = 80;

private static final int DEFAULT_TRAP_NUMBER_VALUE = 1;

private static final int DEFAULT_PREPARATION_TIME_MINUTES_MS = 10;

private static final int DEFAULT_OWN_RALLY_FLAG_VALUE = 1;

private static final int DEFAULT_JOIN_RALLY_FLAG_VALUE = 1;

private static final boolean DEFAULT_CALL_OWN_RALLY_VALUE = false;

private static final boolean DEFAULT_JOIN_RALLY_VALUE = false;

private static final boolean DEFAULT_USE_PETS_VALUE = false;

private static final boolean DEFAULT_RECALL_TROOPS_VALUE = false;

private static final int DEFAULT_FREE_MARCHES_FALLBACK_VALUE = 1;

private boolean callOwnRally;

private boolean joinRally;

private boolean usePets;

private boolean recallTroops;

private static final int TURN_RETRY_SECONDS = 5;
private static final int FORMATION_BACK_STEPS = 3;

private final BearTrapRefusedRallies refusedRallies = new BearTrapRefusedRallies(Clock.systemUTC());

// Without turns, one marked account joins on a shared emulator and the trap does not switch characters.
private BearTrapJoinPriority.Decision joinDecision = new BearTrapJoinPriority.Decision(
        BearTrapJoinPriority.Outcome.JOIN_DISABLED, false);
private boolean loggedJoinGate;

private boolean sharedSlots;
private final BearTrapLateRecall lateRecall = new BearTrapLateRecall();
private BearTrapTurns.Window turn;
private boolean loggedJoinHold;

/** One sample per run of the bot shows how the game marks an own rally that is out. */
private static final AtomicBoolean OWN_RALLY_SAMPLED = new AtomicBoolean();
private boolean warSamplePending;

private int trapNumber;

private int ownRallyFlag;

private int trapPreparationTime;

private LocalDateTime referenceTrapTime;

private boolean isVisuallyTriggered = false;

private static final OcrSettingsData FREE_MARCHES_OCR_SETTINGS_VALUE = OcrSettingsData.assembler()
            .charWhitelist("0123456789/")
            .stripBackground(true)
            .setTextColor(new Color(253, 253, 253))
            .build();

public BearTrapRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

@Override
    protected boolean acceptsInjections() {
        return false;
    }

@Override
    protected void execute() {
        hydrateConfiguration();
        lateRecall.reset();

        if (BearTrapTurns.enabled(profile)) {
            executeTurn();
            return;
        }

        if (!confirmExecutionWindow()) {
            deferToNextWindow();
            return;
        }


        TrapTimingShape timing = null;
        boolean completedWindow = false;
        try {
            initializeOCRHelpersFlow();

            if (isVisuallyTriggered) {
                logInfo(routineLogBearTrapLine("Task was Visually Triggered! Bypassing scheduled configuration and forcing 30-minute Active execution."));
                LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
                timing = new TrapTimingShape(now, now, now.plusMinutes(TRAP_DURATION_MINUTES_VALUE));
            } else {
                timing = computeTrapTiming();
                logTrapTimingFlow(timing);
            }

            LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));

            if (now.isBefore(timing.activationTime)) {
                performPreparationPhase(timing);
            } else {
                logInfo(routineLogBearTrapLine("Trap is already ACTIVE (preparation time passed)"));


                logInfo(routineLogBearTrapLine("Executing essential setup (recall, pets and navigation)..."));
                recallLate();
                if (usePets) {
                    logInfo(routineLogBearTrapLine("Activating pets..."));
                    enablePetsFlow();
                }
                logInfo(routineLogBearTrapLine("Moving camera to Bear Trap " + trapNumber));
                reachBearTrap(trapNumber);
                sleepTask(1000);

            }

            now = LocalDateTime.now(ZoneId.of("UTC"));

            if (now.isBefore(timing.endTime)) {
                performTrapActivePhase(timing.endTime);
            } else {
                logInfo(routineLogBearTrapLine("Trap already ended for this window"));
            }
            completedWindow = true;
        } catch (Exception e) {
            logError(routineLogBearTrapLine("Issue while Bear Trap execution: " + e.getMessage()), e);
        } finally {
            cleanupFlow();
            if (shouldAdvanceToNextTrapWindow(completedWindow, timing, LocalDateTime.now(ZoneId.of("UTC")))) {
                deferToNextWindow();
            } else {
                LocalDateTime retryAt = LocalDateTime.now().plusSeconds(30);
                logWarning(routineLogBearTrapLine(
                        "Bear Trap interrupted before window ended; retrying at "
                                + retryAt.format(DATETIME_FORMATTER)
                                + " without advancing the 2-day schedule."));
                reschedule(retryAt);
            }
        }
    }

    /**
     * One visit of an account that shares the trap with others on its emulator. The queue switches
     * accounts between visits, so only the visit that sees the end moves on to the next trap.
     */
    private void executeTurn() {
        // The turn begins with the early arrival. Leaving then gave the emulator away until after the trap.
        Optional<BearTrapTurns.Window> window = BearTrapTurns.window(profile);
        if (window.isEmpty()) {
            if (BearTrapTurns.leave(profile)) {
                logInfo(routineLogBearTrapLine("The trap ended during another account's turn."));
                cleanupFlow();
            }
            deferToNextWindow();
            return;
        }
        if (!BearTrapTurns.holdsTurn(profile)) {
            reschedule(LocalDateTime.now().plusSeconds(TURN_RETRY_SECONDS));
            return;
        }

        BearTrapTurns.begin(profile);
        sharedSlots = BearTrapTurns.sharesSlots(profile);
        turn = window.get();
        if (BearTrapChoices.flexible(profile)) {
            trapNumber = turn.trap();
            logInfo(routineLogBearTrapLine("Playing Bear Trap " + trapNumber + " starting " + turn.activation() + "."));
        }
        LocalDateTime activation = LocalDateTime.ofInstant(window.get().activation(), ZoneOffset.UTC);
        TrapTimingShape timing = new TrapTimingShape(activation.minusMinutes(trapPreparationTime), activation,
                LocalDateTime.ofInstant(window.get().end(), ZoneOffset.UTC));
        boolean ended = false;
        boolean failed = false;
        LocalDateTime nextTurn = LocalDateTime.now();
        try {
            initializeOCRHelpersFlow();
            boolean atTrap = false;
            if (!BearTrapTurns.isPrepared(profile)) {
                atTrap = prepareForTurns(timing);
            } else if (BearTrapTurns.troopsReturning(profile)) {
                if (sharedSlots) {
                    startRecall();
                } else {
                    recallLate();
                }
            }
            boolean early = utcNow().isBefore(timing.activationTime);
            if (early) {
                if (!waitForActivation(timing)) {
                    logInfo(routineLogBearTrapLine("Prepared. Handing over so that the next account can prepare."));
                    return;
                }
            }
            if (BearTrapTurns.petsPending(profile)) {
                activatePetsForTurns(timing);
            }
            if (early && !atTrap && sharedSlots && callOwnRally) {
                atTrap = reachBearTrap(trapNumber);
            }
            ended = takeTurn(timing.endTime, atTrap);
        } catch (Exception e) {
            TaskControlSignals.rethrowControlSignal(e);
            logError(routineLogBearTrapLine("Turn stopped on an unexpected problem: " + e.getMessage()), e);
            failed = true;
            nextTurn = LocalDateTime.now().plusSeconds(TURN_RETRY_SECONDS);
        } finally {
            ownRallyActive.set(false);
            turn = null;
            if (ended) {
                BearTrapTurns.leave(profile);
                cleanupFlow();
                deferToNextWindow();
            } else {
                BearTrapTurns.finish(profile, failed);
                reschedule(nextTurn);
            }
        }
    }

    /** Returns false when another account needs this emulator to prepare. */
    private boolean waitForActivation(TrapTimingShape timing) {
        while (true) {
            if (BearTrapTurns.peerNeedsPreparation(profile)) {
                return false;
            }
            // Activating while waiting keeps the first seconds of the trap free for the rally.
            if (BearTrapTurns.petsPending(profile)
                    && BearTrapTurnPolicy.petsCoverTrap(Duration.between(utcNow(), timing.endTime))) {
                activatePetsForTurns(timing);
            }
            Duration left = Duration.between(utcNow(), timing.activationTime);
            if ((!sharedSlots && !BearTrapTurns.petsPending(profile))
                    || left.compareTo(BearTrapTurnPolicy.WAIT_STEP) <= 0) {
                sleepTask(left.toMillis() + 2000);
                return true;
            }
            sleepTask(BearTrapTurnPolicy.WAIT_STEP.toMillis());
        }
    }

    /** Returns true when the camera is at the trap afterwards. */
    private boolean prepareForTurns(TrapTimingShape timing) {
        if (sharedSlots) {
            logInfo(routineLogBearTrapLine("Preparing for Bear Trap shared across emulators..."));
            disableAutojoinFlow();
            if (recallTroops) {
                startRecall();
            }
            activatePetsForTurns(timing);
            BearTrapTurns.prepared(profile);
            return false;
        }
        boolean atTrap;
        if (utcNow().isBefore(timing.activationTime)) {
            atTrap = prepareForTrapFlow(() -> activatePetsForTurns(timing));
        } else {
            logInfo(routineLogBearTrapLine("Trap is already active."));
            disableAutojoinFlow();
            recallLate();
            activatePetsForTurns(timing);
            atTrap = reachBearTrap(trapNumber);
            sleepTask(1000);
        }
        if (!atTrap) {
            logInfo(routineLogBearTrapLine("The camera did not reach the trap. Moving there again before calling."));
        }
        BearTrapTurns.prepared(profile);
        return atTrap;
    }

    private void activatePetsForTurns(TrapTimingShape timing) {
        boolean pending = usePets && !activatePetsIfTheyLast(timing.endTime);
        BearTrapTurns.petsPending(profile, pending);
    }

    /** Returns false when the skills would run out before the trap ends, so that they are left for later. */
    private boolean activatePetsIfTheyLast(LocalDateTime trapEnd) {
        Duration untilEnd = Duration.between(utcNow(), trapEnd);
        if (!BearTrapTurnPolicy.petsCoverTrap(untilEnd)) {
            logInfo(routineLogBearTrapLine("Leaving pets for later: their skills last "
                    + BearTrapTurnPolicy.PET_SKILLS_LAST.toMinutes() + " min and the trap ends in "
                    + untilEnd.toMinutes() + " min."));
            return false;
        }
        logInfo(routineLogBearTrapLine("Activating pets..."));
        enablePetsFlow();
        return true;
    }

    /** Recalled troops keep walking home after sign-out, so the slot goes to the next account at once. */
    private void startRecall() {
        logInfo(routineLogBearTrapLine("Recalling gather troops without waiting for their return..."));
        boolean home = recallGatherTroopsFlow(false).allHome();
        BearTrapTurns.troopsReturning(profile, !home);
    }

    /** The recall button belongs to gathering marches only, so rallies already out stay untouched. */
    private void recallLate() {
        if (!recallTroops) {
            return;
        }
        logInfo(routineLogBearTrapLine("Recalling gather troops during the trap..."));
        BearTrapLateRecall.Look look = recallGatherTroopsFlow(false);
        lateRecall.started(look, utcNow());
        rememberReturning(!look.allHome());
        if (lateRecall.holdsOwnRally() && callOwnRally) {
            logInfo(routineLogBearTrapLine("The own rally waits up to "
                    + BearTrapLateRecall.LONGEST_WAIT.toMinutes() + " min for " + look.recalled()
                    + " recalled march(es)."));
        }
    }

    /** Returns true when the marches were looked at again. */
    private boolean followLateRecall() {
        boolean held = lateRecall.holdsOwnRally();
        boolean looked = lateRecall.follow(utcNow(), () -> {
            BearTrapLateRecall.Look look = recallMarches(false);
            rememberReturning(!look.allHome());
            return look;
        });
        if (held && !lateRecall.holdsOwnRally()) {
            logInfo(routineLogBearTrapLine("No longer waiting for recalled troops."));
        }
        return looked;
    }

    private void rememberReturning(boolean returning) {
        if (turn != null) {
            BearTrapTurns.troopsReturning(profile, returning);
        }
    }

    private boolean mayJoinNow() {
        return lateRecall.mayJoin(callOwnRally, this::inspectFreeMarches);
    }

    /** Returns true when the trap ended during this turn. */
    private boolean takeTurn(LocalDateTime trapEnd, boolean atTrap) {
        LocalDateTime started = utcNow();
        RallyAttempts rallyAttempts = new RallyAttempts();
        int emptyChecks = 0;
        int joined = 0;
        boolean called = false;
        boolean waiting = false;

        while (utcNow().isBefore(trapEnd)) {
            checkPreemption();
            Duration untilOwnRally = BearTrapTurns.untilOwnRallyBack(profile);
            if (callOwnRally && BearTrapTurnPolicy.approachTrap(
                    untilOwnRally, Duration.between(utcNow(), trapEnd))) {
                logInfo(routineLogBearTrapLine("Own rally is back in " + untilOwnRally.toSeconds()
                        + "s. Waiting at the trap to call the next one."));
                atTrap = atTrap || reachBearTrap(trapNumber);
                sleepTask(BearTrapTurns.untilOwnRallyBack(profile).toMillis());
            }
            if (followLateRecall()) {
                atTrap = false;
            }
            boolean rallyPending = callOwnRally && !lateRecall.holdsOwnRally()
                    && rallyAttempts.allowed(Duration.between(started, utcNow()))
                    && BearTrapTurnPolicy.canCallAfter(Duration.ZERO, Duration.between(utcNow(), trapEnd))
                    && !BearTrapTurns.ownRallyOut(profile);
            if (rallyPending) {
                atTrap = atTrap || reachBearTrap(trapNumber);
                boolean sent = atTrap && callRallyThisTurn();
                called |= sent;
                Duration attemptedAt = Duration.between(started, utcNow());
                rallyAttempts.record(sent, attemptedAt);
                rallyPending = !sent && rallyAttempts.allowed(attemptedAt);
            }
            // Checking the rally list leaves the trap, so the next call has to move back to it.
            atTrap = false;

            BearTrapTurnPolicy.JoinResult join = holdJoins() || !mayJoinNow()
                    ? BearTrapTurnPolicy.JoinResult.NOTHING_OPEN
                    : handleJoinRallies2();
            joined += join == BearTrapTurnPolicy.JoinResult.JOINED ? 1 : 0;
            emptyChecks = join == BearTrapTurnPolicy.JoinResult.NOTHING_OPEN ? emptyChecks + 1 : 0;

            Optional<Duration> untilPeerCanCall = BearTrapTurns.untilPeerCanCall(profile);
            Duration onTurn = Duration.between(started, utcNow());
            Duration untilEnd = Duration.between(utcNow(), trapEnd);
            boolean wasWaiting = waiting;
            untilOwnRally = BearTrapTurns.untilOwnRallyBack(profile);
            waiting = !sharedSlots && callOwnRally && BearTrapTurnPolicy.waitForOwnRally(
                    untilOwnRally, untilPeerCanCall, onTurn, untilEnd);
            if (waiting && !wasWaiting) {
                logInfo(routineLogBearTrapLine("Keeping the turn: own rally is back in "
                        + untilOwnRally.toSeconds() + "s, sooner than a switch there and back."));
            }
            boolean peerReady = BearTrapTurns.peerReady(profile);
            boolean handOver = sharedSlots
                    ? BearTrapTurnPolicy.handOverSlot(peerReady, BearTrapTurns.nextIsOnAnotherEmulator(profile),
                            onTurn, untilEnd, rallyPending, untilPeerCanCall, join, emptyChecks)
                    : BearTrapTurnPolicy.handOver(peerReady, onTurn,
                            untilEnd, rallyPending, untilPeerCanCall, join, emptyChecks);
            if (!waiting && handOver) {
                logInfo(routineLogBearTrapLine("Turn finished after "
                        + Duration.between(started, utcNow()).toSeconds() + "s: called own rally=" + called
                        + ", join attempts sent=" + joined + ", last check=" + join + "."));
                return false;
            }
            sleepTask(1000);
        }
        return true;
    }

    private boolean holdJoins() {
        boolean hold = BearTrapTurnPolicy.holdJoins(
                BearTrapChoices.otherTrapOpen(profile, turn.trap(), Instant.now()),
                BearTrapChoices.locked(profile, turn.trap(), turn.activation()), callOwnRally);
        if (hold && !loggedJoinHold) {
            loggedJoinHold = true;
            logInfo(routineLogBearTrapLine("Both traps are open. Not joining before the own rally locks this account to trap "
                    + turn.trap() + "."));
        }
        return hold;
    }

    private boolean callRallyThisTurn() {
        ownRallyActive.set(false);
        long marchSeconds = beginOwnRally();
        if (marchSeconds <= 0) {
            logWarning(routineLogBearTrapLine("Own rally was not started; "
                    + captureFrame("own-rally")
                    + "."));
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
            return false;
        }
        BearTrapTurns.rallyOut(profile, BearTrapTurnPolicy.rallySeconds(marchSeconds));
        return true;
    }

    private static LocalDateTime utcNow() {
        return LocalDateTime.now(ZoneId.of("UTC"));
    }

static boolean shouldAdvanceToNextTrapWindow(
            boolean completedWindow, TrapTimingShape timing, LocalDateTime nowUtc) {
        if (completedWindow) {
            return true;
        }
        return timing == null || !nowUtc.isBefore(timing.endTime);
    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.WORLD;
    }

@Override
    public boolean consumesStamina() {
        return false;
    }

@Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

static class TrapTimingShape {
        final LocalDateTime windowStart;
        final LocalDateTime activationTime;
        final LocalDateTime endTime;

        TrapTimingShape(LocalDateTime windowStart, LocalDateTime activationTime, LocalDateTime endTime) {
            this.windowStart = windowStart;
            this.activationTime = activationTime;
            this.endTime = endTime;
        }
    }

private static class MarchStatusShape {
        final boolean hasRecallButton;
        final boolean hasViewButton;
        final boolean hasSpeedupButton;

        MarchStatusShape(boolean hasRecallButton, boolean hasViewButton, boolean hasSpeedupButton) {
            this.hasRecallButton = hasRecallButton;
            this.hasViewButton = hasViewButton;
            this.hasSpeedupButton = hasSpeedupButton;
        }

        boolean noMarchesFound() {
            return !hasRecallButton && !hasViewButton && !hasSpeedupButton;
        }
    }

private void refreshNextWindowDateTime() {
        BearTrapHelper.WindowResult result = resolveWindowState();

        LocalDateTime nextWindowStart = LocalDateTime.ofInstant(
                result.getNextWindowStart(),
                ZoneId.of("UTC"));

        LocalDateTime nextTrapActivation = nextWindowStart.plusMinutes(trapPreparationTime);

        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("dd-MM-yyyy HH:mm");
        String formattedDateTime = nextTrapActivation.format(formatter);

        logInfo(routineLogBearTrapLine("Updating next trap activation time to: " + formattedDateTime + " UTC"));

        ConfigService.obtain().writeAccountSetting(
                profile,
                selectedTrapScheduleKey(),
                formattedDateTime);
    }

private void requeueDisabledTasksFlow() {
        logInfo(routineLogBearTrapLine("Re-queueing tasks after Bear Trap event..."));

        TaskQueue queue = dev.frostguard.engine.service.ScheduleService.obtain().getCoordinator().getQueue(profile.getId());

        if (queue == null) {
            logError(routineLogBearTrapLine("Could not access task queue for profile " + profile.getName()));
            return;
        }

        requeueGatherTaskFlow(queue);
        requeueAutojoinTaskFlow(queue);

        sleepTask(1000);

    }

private void initializeOCRHelpersFlow() {
        BotOcrEngine provider = new BotOcrEngine(emuManager, EMULATOR_NUMBER);
        this.durationHelper = new ResilientOcrExecutor<>(provider);
    }

private void requeueAutojoinTaskFlow(TaskQueue queue) {
        logInfo(routineLogBearTrapLine("Inspecting autojoin task..."));

        Boolean autojoinEnabled = profile.getConfig(
                ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL,
                Boolean.class);

        if (Boolean.TRUE.equals(autojoinEnabled)) {
            queue.runNow(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, true);
            logInfo(routineLogBearTrapLine("Re-queued Alliance Autojoin task"));
        }
    }

private void performPreparationPhase(TrapTimingShape timing) {
        LocalDateTime activationTime = timing.activationTime;
        LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
        long secondsUntilActivation = ChronoUnit.SECONDS.between(now, activationTime);

        logInfo(routineLogBearTrapLine("PREPARATION PHASE: " + secondsUntilActivation + " seconds until trap auto-activates"));

        boolean[] petsPending = {false};
        prepareForTrapFlow(() -> petsPending[0] = !activatePetsIfTheyLast(timing.endTime));

        if (petsPending[0]) {
            sleepTask(Duration.between(utcNow(),
                    timing.endTime.minus(BearTrapTurnPolicy.PET_SKILLS_LAST)).toMillis() + 1000);
            activatePetsIfTheyLast(timing.endTime);
        }

        now = LocalDateTime.now(ZoneId.of("UTC"));
        secondsUntilActivation = ChronoUnit.SECONDS.between(now, activationTime);

        if (secondsUntilActivation > 0) {
            logInfo(routineLogBearTrapLine("Waiting for trap auto-activation in " + secondsUntilActivation + " seconds..."));
            sleepTask((secondsUntilActivation * 1000) + 2000);

        }

        logInfo(routineLogBearTrapLine("Trap has been ACTIVATED automatically!"));
    }

private String routineLogBearTrapLine(String note) {
        return "BearTrapRoutine | " + note;
    }

private BearTrapLateRecall.Look recallGatherTroopsFlow(boolean waitForReturn) {
        // pernerch/2026-07-02: record recall timestamp in profile config BEFORE recalling.
        // GatherRoutine reads GATHER_LAST_RECALL_TIME_STRING on startup and uses it to wait
        // for troops to return home before re-deploying (checkTroopReturnPending).
        writeProfileSetting(
            dev.frostguard.api.configs.ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING,
            java.time.LocalDateTime.now().toString());
        logInfo(routineLogBearTrapLine("Gather recall timestamp stored for troop-return tracking."));
        return recallMarches(waitForReturn);
    }

private BearTrapLateRecall.Look recallMarches(boolean waitForReturn) {
        int recalled = 0;
        int attempt = 0;
        boolean triedExpandPanel = false;

        int limit = waitForReturn ? MAX_GATHER_RECALL_ATTEMPTS_LIMIT : BearTrapTurnPolicy.MAX_RECALLS_WITHOUT_WAITING;
        while (attempt < limit) {
            attempt++;

            MarchStatusShape status;
            try {
                status = inspectMarchStatus();
            } catch (dev.frostguard.engine.error.ADBConnectionException e) {
                logWarning(routineLogBearTrapLine(
                        "Transient ADB error while checking gather marches (attempt " + attempt + "): " + e.getMessage()));
                sleepTask(2000);
                continue;
            }

            logDebug(routineLogBearTrapLine(String.format(
                    "recallGatherTroopsFlow status => returning:%b view:%b speedup:%b (attempt %d)",
                    status.hasRecallButton, status.hasViewButton, status.hasSpeedupButton, attempt)));

            if (status.noMarchesFound()) {
                logInfo(routineLogBearTrapLine("Zero march indicators detected. All gather troops are recalled or none present."));
                return new BearTrapLateRecall.Look(recalled, true);
            }

            // Compact World march panel only shows 2 rows; expand it via the header arrow
            // so marches 3-6 are visible and recalled before waiting for them to return.
            if (!triedExpandPanel && !isMarchPanelExpanded()) {
                logInfo(routineLogBearTrapLine("Marching panel is in compact view; tapping expand arrow to reveal all marches."));
                tapInside(new PointData(16, 228), new PointData(36, 246), 1, 400);
                triedExpandPanel = true;
                continue;
            }

            if (status.hasRecallButton) {
                if (recallMarchFlow()) {
                    recalled++;
                }
                continue;
            }

            if (!waitForReturn) {
                logInfo(routineLogBearTrapLine("No march left to recall. The others keep moving on their own."));
                return new BearTrapLateRecall.Look(recalled, false);
            }

            if (status.hasViewButton || status.hasSpeedupButton) {
                logInfo(routineLogBearTrapLine("Troops are still marching - waiting for them to return"));
                sleepTask(1000);
            }

            sleepTask(200);
        }

        if (!waitForReturn) {
            logWarning(routineLogBearTrapLine("Recall stopped after " + limit
                    + " attempts; " + captureFrame("recall-unfinished") + ". Trying again later."));
            return new BearTrapLateRecall.Look(recalled, false);
        }
        logError(routineLogBearTrapLine("recallGatherTroopsFlow exceeded max attempts (" + MAX_GATHER_RECALL_ATTEMPTS_LIMIT +
                "), exiting to avoid deadlock"));
        return new BearTrapLateRecall.Look(recalled, false);
    }

private boolean isMarchPanelExpanded() {
        SearchConfig caretSearch = SearchConfig.builder()
                .withArea(AreaData.of(0, 160, 120, 620))
                .withThreshold(85)
                .withMaxAttempts(1)
                .build();
        return templateSearchHelper.locatePattern(MARCHES_AREA_COLLAPSE_CARET_CURRENT, caretSearch).isFound()
                || templateSearchHelper.locatePattern(MARCHES_AREA_COLLAPSE_CARET, caretSearch).isFound();
    }

private void performTrapActivePhase(LocalDateTime trapEndTime) {
        logInfo(routineLogBearTrapLine("=== TRAP IS NOW ACTIVE - Starting strategy execution ==="));

        LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
        long iterationCount = 0;

        while (now.isBefore(trapEndTime)) {
            checkPreemption();

            iterationCount++;
            long secondsRemaining = ChronoUnit.SECONDS.between(now, trapEndTime);

            followLateRecall();
            if (!lateRecall.holdsOwnRally()) {
                tryStartOwnRallyFlow(secondsRemaining);
            }
            if (mayJoinNow()) {
                handleJoinRallies2();
            }

            logPeriodicStatusFlow(iterationCount, secondsRemaining);

            now = LocalDateTime.now(ZoneId.of("UTC"));
            sleepTask(1000);

        }

        logInfo(routineLogBearTrapLine("=== TRAP ENDED - Strategy execution completed ==="));
    }

private boolean confirmExecutionWindow() {


        isVisuallyTriggered = false;


        try {
            ImageSearchResultData result = emuManager.locatePattern(
                    profile.getEmulatorNumber(),
                    TemplatesEnum.BEAR_HUNT_IS_RUNNING,
                    90);
            if (result.isFound()) {
                logInfo(routineLogBearTrapLine("Confirmed: Bear Hunt is VISUALLY ACTIVE. Overriding time window check."));
                isVisuallyTriggered = true;
                return true;
            }
        } catch (Exception e) {
            logWarning(routineLogBearTrapLine("Visual check did not complete in confirmExecutionWindow: " + e.getMessage()));
        }

        if (!hasInsideWindow()) {
            logWarning(routineLogBearTrapLine("Execute called OUTSIDE valid window. Planning next run..."));
            return false;
        }

        logInfo(routineLogBearTrapLine("Confirmed: We are INSIDE a valid execution window"));
        return true;
    }

private boolean touchBearTrapGoButton(int trapNumber) {
        Optional<AreaData> go = waitForTrapGo(trapNumber);
        if (go.isEmpty()) {
            tapInside(SPECIAL_BUILDINGS_BUTTON_TL_VALUE, SPECIAL_BUILDINGS_BUTTON_BR_VALUE, 1, 300);
            sleepTask(500);
            go = waitForTrapGo(trapNumber);
        }
        if (go.isEmpty()) {
            logWarning(routineLogBearTrapLine("Bear Trap " + trapNumber
                    + " Go was not on Special Buildings; " + captureFrame("trap-not-reached") + "."));
            return false;
        }
        tapInside(go.get());
        return true;
    }

private Optional<AreaData> waitForTrapGo(int trapNumber) {
        for (int check = 1; check <= 10; check++) {
            sleepTask(500);
            Optional<AreaData> go = trapScreen().goToTrapButton(trapNumber);
            if (go.isPresent()) {
                return go;
            }
        }
        return Optional.empty();
    }

private boolean waitForTerritoryPage() {
        for (int check = 1; check <= 10; check++) {
            if (trapScreen().isTerritory()) {
                return true;
            }
            sleepTask(500);
        }
        return trapScreen().isTerritory();
    }

private TrapArrowScreen trapScreen() {
        return new TrapArrowScreen(emuManager.captureScreen(EMULATOR_NUMBER), this::readTrapText);
    }

private String readTrapText(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text;
        } catch (OcrException exception) {
            logDebug(routineLogBearTrapLine("Trap text could not be read: " + exception.getMessage()));
            return "";
        }
    }

private LocalDateTime resolveConfigDateTime(ConfigurationKeyEnum key) {
        LocalDateTime value = profile.getConfig(key, LocalDateTime.class);
        if (value == null) {
            logWarning(routineLogBearTrapLine("Reference trap time not configured, using default: now + 1 hour"));
            return LocalDateTime.now(ZoneId.of("UTC")).plusHours(1);
        }
        return value;
    }

private void requeueGatherTaskFlow(TaskQueue queue) {
        logInfo(routineLogBearTrapLine("Inspecting Gather Resources task..."));

        Boolean gatherEnabled = profile.getConfig(
                ConfigurationKeyEnum.GATHER_TASK_BOOL,
                Boolean.class);

        if (Boolean.TRUE.equals(gatherEnabled)) {
            queue.runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
            logInfo(routineLogBearTrapLine("Re-queued Gather Resources task"));
        }
    }

private void logPeriodicStatusFlow(long iterationCount, long secondsRemaining) {
        if (iterationCount % STATUS_LOG_INTERVAL_VALUE == 0) {
            long minutesRemaining = secondsRemaining / 60;
            logInfo(routineLogBearTrapLine("Trap active - " + minutesRemaining + " minutes " +
                    (secondsRemaining % 60) + " seconds remaining"));
        }
    }

private void tryStartOwnRallyFlow(long secondsRemaining) {
        if (!callOwnRally || ownRallyActive.get() || secondsRemaining <= OWN_RALLY_MIN_REMAINING_SECONDS_VALUE) {
            return;
        }

        try {
            long marchDurationSeconds = beginOwnRally();

            if (marchDurationSeconds > 0) {
                LocalDateTime now = LocalDateTime.now(ZoneId.of("UTC"));
                LocalDateTime returnTime = now.plusSeconds(marchDurationSeconds * 2 + 3)
                        .plusMinutes(RALLY_RETURN_BUFFER_MINUTES_VALUE);

                logInfo(routineLogBearTrapLine("Own rally started finished cleanly, returning in: " + returnTime.format(TIME_FORMATTER)));
                ownRallyActive.set(true);
                queueRallyFlagReset(marchDurationSeconds);
                sleepTask(500);

            } else {
                logWarning(routineLogBearTrapLine("Could not start rally (may already be active)"));
            }
        } catch (dev.frostguard.engine.error.ADBConnectionException e) {
            logWarning(routineLogBearTrapLine("ADB connection error during rally startup (emulator may be lagging): " + e.getMessage()));
            logDebug(routineLogBearTrapLine("Skipping this rally startup attempt, will retry on next cycle"));
            ownRallyActive.set(false);


        } catch (Exception e) {
            logError(routineLogBearTrapLine("Unexpected error during rally startup: " + e.getMessage()), e);
            ownRallyActive.set(false);


        }
    }

private boolean resolveConfigBoolean(ConfigurationKeyEnum key, boolean defaultValue) {
        Boolean value = profile.getConfig(key, Boolean.class);
        return (value != null) ? value : defaultValue;
    }

private void hydrateConfiguration() {
        this.trapNumber = resolveConfigInt(BEAR_TRAP_NUMBER_INT, DEFAULT_TRAP_NUMBER_VALUE);
        this.referenceTrapTime = resolveConfigDateTime(selectedTrapScheduleKey());
        this.trapPreparationTime = resolveConfigInt(BEAR_TRAP_PREPARATION_TIME_INT, DEFAULT_PREPARATION_TIME_MINUTES_MS);
        this.callOwnRally = resolveConfigBoolean(BEAR_TRAP_CALL_RALLY_BOOL, DEFAULT_CALL_OWN_RALLY_VALUE);
        this.joinRally = resolveConfigBoolean(BEAR_TRAP_JOIN_RALLY_BOOL, DEFAULT_JOIN_RALLY_VALUE);
        this.usePets = resolveConfigBoolean(BEAR_TRAP_ACTIVE_PETS_BOOL, DEFAULT_USE_PETS_VALUE);
        this.recallTroops = resolveConfigBoolean(BEAR_TRAP_RECALL_TROOPS_BOOL, DEFAULT_RECALL_TROOPS_VALUE);
        this.ownRallyFlag = resolveConfigInt(BEAR_TRAP_RALLY_FLAG_INT, DEFAULT_OWN_RALLY_FLAG_VALUE);


        this.joinFlags = decodeJoinFlags();
        this.currentJoinFlagIndex = BearTrapTurns.enabled(profile) ? currentJoinFlagIndex % joinFlags.size() : 0;
        this.joinDecision = BearTrapJoinPriority.decide(profile, ProfileService.obtain().fetchAllAccounts());


        logDebug(routineLogBearTrapLine(String.format(
                "Configuration loaded - Trap: %d, PrepTime: %dmin, OwnRally: %s (flag:%d), JoinRally: %s (flags:%s), Pets: %s, Recall: %s, JoinDecision: %s",
                trapNumber, trapPreparationTime, callOwnRally, ownRallyFlag, joinRally, joinFlags, usePets,
                recallTroops, joinDecision.outcome())));
    }

private ConfigurationKeyEnum selectedTrapScheduleKey() {
        return BearTrapParticipationSchedule.scheduleKey(trapNumber);
    }

private int resolveNextJoinFlag() {
        if (joinFlags.isEmpty()) {
            return DEFAULT_JOIN_RALLY_FLAG_VALUE;
        }

        int flag = joinFlags.get(currentJoinFlagIndex);
        currentJoinFlagIndex = (currentJoinFlagIndex + 1) % joinFlags.size();

        return flag;
    }

private void queueRallyFlagReset(long marchSeconds) {
        long durationSeconds = RALLY_DURATION_BASE_MINUTES_VALUE * 60 +
                marchSeconds * 2 -
                RALLY_DURATION_BUFFER_SECONDS_VALUE;

        if (rallyScheduler == null || rallyScheduler.isShutdown() || rallyScheduler.isTerminated()) {
            rallyScheduler = Executors.newSingleThreadScheduledExecutor();
        }
        rallyResetTask = rallyScheduler.schedule(
                () -> {
                    ownRallyActive.set(false);
                    logInfo(routineLogBearTrapLine("Rally active flag automatically reset after duration"));
                },
                durationSeconds,
                TimeUnit.SECONDS);

        logDebug(routineLogBearTrapLine("Scheduled rally flag reset in " + durationSeconds + " seconds"));
    }

private void disableAutojoinFlow() {
        ImageSearchResultData warButton = findAllianceEntry(ALLIANCE_WAR_BUTTON, "War", "autojoin");
        if (!warButton.isFound()) {
            return;
        }

        tapInside(warButton.getPoint(), warButton.getPoint(), 1, 1000);
        sleepTask(1000);


        tapInside(AUTOJOIN_BUTTON_TL_VALUE, AUTOJOIN_BUTTON_BR_VALUE, 1, 1500);
        sleepTask(500);


        tapInside(AUTOJOIN_STOP_BUTTON_TL_VALUE, AUTOJOIN_STOP_BUTTON_BR_VALUE, 1, 500);
        sleepTask(500);


        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
    }

/** Leaves the map on screen when the entry stays missing, so that recall and pets still work. */
private ImageSearchResultData findAllianceEntry(TemplatesEnum entry, String name, String purpose) {
        return BearTrapAllianceMenu.find(new BearTrapAllianceMenu.Screen() {
            @Override
            public void openAlliance() {
                tapInside(ALLIANCE_BUTTON_TL_VALUE, ALLIANCE_BUTTON_BR_VALUE);
                sleepTask(3000);
            }

            @Override
            public ImageSearchResultData findEntry() {
                return templateSearchHelper.locatePattern(entry, BearTrapAllianceMenu.ENTRY_SEARCH);
            }

            @Override
            public String noticeTitle() {
                return readAllianceNoticeTitle();
            }

            @Override
            public void closeNotice() {
                closeAllianceNotice();
            }

            @Override
            public void missing(int attempt) {
                String note = "Alliance " + name + " button not detected (" + attempt + "/"
                        + BearTrapAllianceMenu.TRIES + ")";
                if (attempt < BearTrapAllianceMenu.TRIES) {
                    logInfo(routineLogBearTrapLine(note + ". Opening the Alliance menu again."));
                } else {
                    logWarning(routineLogBearTrapLine(note + "; " + captureFrame(purpose + "-menu") + "."));
                }
            }

            @Override
            public void backToMap() {
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
            }
        });
    }

private BearTrapHelper.WindowResult resolveWindowState() {
        Instant referenceUTC = referenceTrapTime.atZone(ZoneId.of("UTC")).toInstant();
        return BearTrapHelper.calculateWindow(referenceUTC, trapPreparationTime);
    }

/** Returns true when the camera is at the trap afterwards. */
private boolean prepareForTrapFlow(Runnable activatePets) {
        logInfo(routineLogBearTrapLine("Preparing for Bear Trap event..."));

        logInfo(routineLogBearTrapLine("Disabling autojoin..."));
        disableAutojoinFlow();

        if (recallTroops) {
            logInfo(routineLogBearTrapLine("Recalling all gather troops to the city..."));
            recallGatherTroopsFlow(true);
        }

        if (usePets) {
            activatePets.run();
        }

        logInfo(routineLogBearTrapLine("Moving camera to Bear Trap " + trapNumber));
        boolean atTrap = reachBearTrap(trapNumber);
        sleepTask(1000);
        return atTrap;
    }

private MarchStatusShape inspectMarchStatus() {
        ImageSearchResultData returningArrow = templateSearchHelper.locatePattern(
                MARCHES_AREA_RECALL_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        ImageSearchResultData marchView = templateSearchHelper.locatePattern(
                MARCHES_AREA_VIEW_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        ImageSearchResultData marchSpeedup = templateSearchHelper.locatePattern(
                MARCHES_AREA_SPEEDUP_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        return new MarchStatusShape(
                returningArrow != null && returningArrow.isFound(),
                marchView != null && marchView.isFound(),
                marchSpeedup != null && marchSpeedup.isFound());
    }

private int inspectFreeMarches() {
        checkPreemption();

        emuManager.captureScreen(EMULATOR_NUMBER);
        ResilientOcrExecutor<Integer> frameReader =
                new ResilientOcrExecutor<>(provider.reusingLastFrame());

        Integer used = frameReader.attemptRecognition(
                FREE_MARCHES_OCR_TL_VALUE,
                FREE_MARCHES_OCR_BR_VALUE,
                5,
                10L,
                FREE_MARCHES_OCR_SETTINGS_VALUE,
                RegexNumberParser::hasFractionSyntax,
                RegexNumberParser::numerator);

        checkPreemption();


        Integer total = frameReader.attemptRecognition(
                FREE_MARCHES_OCR_TL_VALUE,
                FREE_MARCHES_OCR_BR_VALUE,
                5,
                10L,
                FREE_MARCHES_OCR_SETTINGS_VALUE,
                RegexNumberParser::hasFractionSyntax,
                RegexNumberParser::denominator);

        int freeMarches;

        if (used != null && total != null) {
            freeMarches = total - used;
            logInfo(routineLogBearTrapLine("Free marches: " + freeMarches));
        } else {


            freeMarches = DEFAULT_FREE_MARCHES_FALLBACK_VALUE;
            logInfo(routineLogBearTrapLine("Could not read marches (counter may not be visible yet), using default value: " + freeMarches));
        }

        return freeMarches;
    }

private BearTrapTurnPolicy.JoinResult handleJoinRallies2() {
        if (!joinDecision.join()) {
            if (!loggedJoinGate) {
                logInfo(routineLogBearTrapLine(joinSkipReason(joinDecision.outcome())));
                loggedJoinGate = true;
            }
            return BearTrapTurnPolicy.JoinResult.NOT_JOINING;
        }
        if (joinDecision.sharedEmulator() && !loggedJoinGate) {
            logInfo(routineLogBearTrapLine(
                    "Joining rallies as the priority account for this emulator."));
            loggedJoinGate = true;
        }

        try {
            int freeMarches = inspectFreeMarches();

            if (freeMarches > 0) {
                if (openWarScreen()) {
                    return manageJoinRallies()
                            ? BearTrapTurnPolicy.JoinResult.JOINED
                            : BearTrapTurnPolicy.JoinResult.NOTHING_OPEN;
                }
                return BearTrapTurnPolicy.JoinResult.NOTHING_OPEN;
            }
            return BearTrapTurnPolicy.JoinResult.NO_FREE_MARCH;
        } catch (dev.frostguard.engine.error.ADBConnectionException e) {
            logWarning(routineLogBearTrapLine("ADB connection error during rally joining (emulator may be lagging): " + e.getMessage()));
            logDebug(routineLogBearTrapLine("Skipping this rally join iteration, will retry on next cycle"));


        } catch (TaskPreemptedException | StopExecutionException e) {
            throw e;
        } catch (Exception e) {
            logError(routineLogBearTrapLine("Unexpected error during rally joining: " + e.getMessage()), e);


        }
        return BearTrapTurnPolicy.JoinResult.NOTHING_OPEN;
    }

private boolean openWarScreen() {
        ImageSearchResultData warButton = templateSearchHelper.locatePattern(
                GAME_HOME_WAR,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());
        if (!warButton.isFound()) {
            return false;
        }
        logInfo(routineLogBearTrapLine("Entering war section to check for rallies"));
        tapInside(warButton);
        return true;
    }

/** Returns true when a march was sent to a rally. */
private boolean manageJoinRallies() {
        boolean joined = BearTrapJoinScan.joinOne(new BearTrapJoinScan.WarScreen<OpenRally>() {
            private boolean leftWarScreen;

            @Override
            public OpenRally nextOpen() {
                return leftWarScreen && !openWarScreen() ? null : findOpenRally();
            }

            @Override
            public boolean openFormation(OpenRally rally) {
                return openJoinFormation(rally.joinButton());
            }

            @Override
            public void refused(OpenRally rally) {
                refusedRallies.add(rally.warFrame(), rally.joinButton().getPoint());
            }

            @Override
            public BearTrapJoinScan.Sent send() {
                return sendJoinMarch();
            }

            @Override
            public void backOut() {
                leaveFormationScreen();
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
                leftWarScreen = true;
            }
        });
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
        return joined;
    }

private record OpenRally(ImageSearchResultData joinButton, BufferedImage warFrame) {
    }

/** Joined rallies stay at the top with a grey '+' until they leave, so the open ones can be further down. */
private OpenRally findOpenRally() {
        BufferedImage previous = null;
        int passed = 0;
        for (int scrolls = 0; ; scrolls++) {
            List<ImageSearchResultData> plusCandidates = templateSearchHelper.locateAllPatterns(
                    BEAR_JOIN_PLUS_ICON,
                    SearchConfig.builder()
                            .withThreshold(90)
                            .withMaxAttempts(scrolls == 0 ? 2 : 1)
                            .withMaxResults(8)
                            .build());

            RawImageData captured = emuManager.captureScreen(EMULATOR_NUMBER);
            if (warSamplePending) {
                warSamplePending = false;
                logInfo(routineLogBearTrapLine("Sample of the War list while the own rally is out; "
                        + TaskDiagnosticSnapshots.capture(captured, "beartrap", "own-rally-war", profile) + "."));
            }
            BufferedImage warFrame = ImageConverter.toBufferedImage(captured);
            for (ImageSearchResultData joinButton : greenJoinPluses(warFrame, plusCandidates)) {
                if (!refusedRallies.contains(warFrame, joinButton.getPoint())) {
                    return new OpenRally(joinButton, warFrame);
                }
            }
            passed += plusCandidates == null ? 0 : plusCandidates.size();
            boolean endOfList = previous != null && !BearTrapJoinScan.listMoved(previous, warFrame);
            if (passed == 0 || endOfList || scrolls == BearTrapJoinScan.MAX_SCROLLS) {
                logInfo(routineLogBearTrapLine("No joinable rallies with an active green '+' button right now (joined or refused="
                        + passed + ", scrolls=" + scrolls + ")."));
                return null;
            }
            previous = warFrame;
            swipe(BearTrapJoinScan.SCROLL_FROM, BearTrapJoinScan.SCROLL_TO, 600);
            sleepTask(600);
        }
    }

private boolean openJoinFormation(ImageSearchResultData plusIcon) {
        if (tapJoinPlus(plusIcon)) {
            return true;
        }

        BufferedImage afterTap = currentScreen();
        boolean leftDetail = false;
        if (BearTrapJoinScan.rallyDetailOpen(afterTap)) {
            logInfo(routineLogBearTrapLine(
                    "Join '+' opened the rally detail instead of the formation. Backing out and tapping the same rally again."));
            pressBack();
            sleepTask(500);
            afterTap = currentScreen();
            leftDetail = true;
        }
        if (BearTrapJoinScan.warRallyListOpen(afterTap)) {
            if (!leftDetail) {
                logInfo(routineLogBearTrapLine("Join '+' left the War list open. Tapping the same rally again."));
            }
            if (tapJoinPlus(plusIcon)) {
                logInfo(routineLogBearTrapLine("Join formation opened on the second tap of the same rally."));
                return true;
            }
        }

        // Verify the join formation/deploy screen actually opened before tapping any flag.
        // Tapping a flag while still on the War screen hits the rally card or Solo tab.
        logInfo(routineLogBearTrapLine(
                "Join formation screen did not open after tapping '+' (rally may be full, already joined, or marching); "
                        + captureFrame("join-refused") + ". Trying the next rally."));
        return false;
    }

private boolean tapJoinPlus(ImageSearchResultData plusIcon) {
        tapInside(plusIcon.getPoint(), plusIcon.getPoint(), 1, 100);
        sleepTask(500);
        return deployVisible(2);
    }

private BufferedImage currentScreen() {
        RawImageData captured = emuManager.captureScreen(EMULATOR_NUMBER);
        return ImageConverter.toBufferedImage(captured);
    }

private BearTrapJoinScan.Sent sendJoinMarch() {
        int selectedFlag = resolveNextJoinFlag();
        logInfo(routineLogBearTrapLine("Joining rally with flag #" + selectedFlag + " (rotation: " + joinFlags + ")"));

        if (!marchHelper.selectFlag(selectedFlag)) {
            logWarning(routineLogBearTrapLine(
                    "Configured join formation #" + selectedFlag + " is unavailable; cancelling this join"));
            return BearTrapJoinScan.Sent.FORMATION_UNAVAILABLE;
        }

        ImageSearchResultData deploy = findDeployButton(TEMPLATE_SEARCH_RETRIES_MAX_VALUE);
        if (!deploy.isFound()) {
            logWarning(routineLogBearTrapLine("Deploy button not detected after selecting flag."));
            return BearTrapJoinScan.Sent.FORMATION_UNAVAILABLE;
        }
        return deployAndVerify(deploy, "join-refused")
                ? BearTrapJoinScan.Sent.LEFT
                : BearTrapJoinScan.Sent.REFUSED;
    }

/** Never confirms a warning: a march that arrives late or is cut down is worth less than another rally. */
private boolean deployAndVerify(ImageSearchResultData deploy, String refusal) {
        Runnable unlock = turn == null ? () -> { }
                : BearTrapChoices.lock(profile, turn.trap(), turn.activation());
        tapInside(deploy);
        boolean left = BearTrapJoinScan.marchLeft(this::formationOpen, () -> sleepTask(700),
                () -> logInfo(routineLogBearTrapLine("Formation screen still open after Deploy; "
                        + captureFrame(refusal) + ".")));
        if (!left) {
            unlock.run();
            logWarning(routineLogBearTrapLine(
                    "The game did not send the march (rally full, late arrival, or troop limit). Backing out."));
        }
        return left;
    }

/** Closes a warning first, then the formation screen, then a rally detail opened by a missed '+'. */
private void leaveFormationScreen() {
        for (int step = 0; step < FORMATION_BACK_STEPS; step++) {
            if (warningVisible()) {
                tapInside(BearTrapJoinScan.WARNING_CLOSE);
            } else if (deployVisible(1)) {
                pressBack();
            } else if (BearTrapJoinScan.rallyDetailOpen(currentScreen())) {
                pressBack();
            } else {
                return;
            }
            sleepTask(500);
        }
    }

/** A warning blurs the screen below it, so the Deploy button alone does not tell. */
private boolean formationOpen() {
        return deployVisible(1) || warningVisible();
    }

private boolean warningVisible() {
        return templateSearchHelper.locatePattern(
                DEPLOY_CONFIRMATION_DIALOG,
                SearchConfig.builder()
                        .withThreshold(BearTrapJoinScan.WARNING_THRESHOLD)
                        .withMaxAttempts(1)
                        .withArea(BearTrapJoinScan.WARNING_TITLE)
                        .build()).isFound();
    }

private boolean deployVisible(int attempts) {
        return findDeployButton(attempts).isFound();
    }

private ImageSearchResultData findDeployButton(int attempts) {
        return templateSearchHelper.locatePattern(
                BEAR_DEPLOY_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(attempts)
                        .build());
    }

private String captureFrame(String situation) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "beartrap", situation, profile);
    }

/** Active join buttons from top to bottom, so that a position means the same rally on the next look. */
static List<ImageSearchResultData> greenJoinPluses(BufferedImage frame, List<ImageSearchResultData> candidates) {
        if (frame == null || candidates == null) {
            return List.of();
        }
        return candidates.stream()
                .filter(candidate -> isGreenJoinPlus(frame, candidate))
                .sorted(Comparator.comparingInt((ImageSearchResultData hit) -> hit.getPoint().getY()))
                .toList();
    }

static boolean isGreenJoinPlus(BufferedImage frame, ImageSearchResultData hit) {
        if (frame == null || hit == null || !hit.isFound() || hit.getPoint() == null) {
            return false;
        }
        AreaData matchedArea = hit.getMatchedArea();
        AreaData area = matchedArea != null ? matchedArea : AreaData.of(
                Math.max(0, hit.getPoint().getX() - 28),
                Math.max(0, hit.getPoint().getY() - 28),
                Math.min(frame.getWidth() - 1, hit.getPoint().getX() + 28),
                Math.min(frame.getHeight() - 1, hit.getPoint().getY() + 28));
        return PixelStats.count(frame, area, GameColors::isVividGreen) >= JOIN_PLUS_GREEN_PIXEL_MIN;
    }

private void logTrapTimingFlow(TrapTimingShape timing) {
        logInfo(routineLogBearTrapLine("Preparation window: " + timing.windowStart.format(DATETIME_FORMATTER) + " to " +
                timing.activationTime.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Trap will auto-activate at: " + timing.activationTime.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Trap will end at: " + timing.endTime.format(DATETIME_FORMATTER)));
    }

private void deferToNextWindow() {
        if (BearTrapChoices.flexible(profile)) {
            Optional<BearTrapParticipationSchedule.Plan> plan = BearTrapParticipationSchedule.resolve(profile);
            if (plan.isPresent()) {
                logInfo(routineLogBearTrapLine("Planning next run for Bear Trap " + plan.get().trapNumber()
                        + " (Local): " + plan.get().nextRun().format(DATETIME_FORMATTER)));
                reschedule(plan.get().nextRun());
                return;
            }
        }
        BearTrapHelper.WindowResult result = resolveWindowState();

        Instant nextRun = result.getNextWindowStart();
        if (BearTrapTurns.enabled(profile)) {
            nextRun = BearTrapParticipationSchedule.resolve(profile)
                    .map(plan -> plan.nextRun().atZone(ZoneId.systemDefault()).toInstant())
                    .filter(arrival -> arrival.isBefore(result.getNextWindowStart()))
                    .orElse(nextRun);
        }

        LocalDateTime nextWindowStart = LocalDateTime.ofInstant(nextRun, ZoneId.systemDefault());

        LocalDateTime nextWindowStartUtc = LocalDateTime.ofInstant(nextRun, ZoneId.of("UTC"));

        logInfo(routineLogBearTrapLine("Planning next run Bear Trap for (UTC): " + nextWindowStartUtc.format(DATETIME_FORMATTER)));
        logInfo(routineLogBearTrapLine("Planning next run Bear Trap for (Local): " + nextWindowStart.format(DATETIME_FORMATTER)));

        reschedule(nextWindowStart);
        refreshNextWindowDateTime();
    }

private TrapTimingShape computeTrapTiming() {
        BearTrapHelper.WindowResult window = resolveWindowState();

        LocalDateTime windowStart = LocalDateTime.ofInstant(
                window.getCurrentWindowStart(),
                ZoneId.of("UTC"));
        LocalDateTime windowEnd = LocalDateTime.ofInstant(
                window.getCurrentWindowEnd(),
                ZoneId.of("UTC"));

        LocalDateTime activationTime = windowEnd.minusMinutes(TRAP_ACTIVATION_OFFSET_MINUTES_VALUE);
        LocalDateTime endTime = activationTime.plusMinutes(TRAP_DURATION_MINUTES_VALUE);

        return new TrapTimingShape(windowStart, activationTime, endTime);
    }

private int resolveConfigInt(ConfigurationKeyEnum key, int defaultValue) {
        Integer value = profile.getConfig(key, Integer.class);
        return (value != null) ? value : defaultValue;
    }

private String joinSkipReason(BearTrapJoinPriority.Outcome outcome) {
        return switch (outcome) {
            case SHARED_OTHER_ACCOUNT ->
                    "Skipping rally joining. Another account on this emulator is the priority joiner.";
            case SHARED_UNMARKED ->
                    "Skipping rally joining because this profile shares an emulator and is not marked as the priority joiner.";
            case JOIN, JOIN_DISABLED ->
                    "Skipping rally joining because joining is disabled.";
        };
    }

private boolean recallMarchFlow() {
        logInfo(routineLogBearTrapLine("Returning arrow detected - attempting to tap recall button"));

        ImageSearchResultData recallButton = templateSearchHelper.locatePattern(
                MARCHES_AREA_RECALL_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_VALUE)
                        .build());

        if (recallButton.isFound()) {
            tapInside(recallButton.getPoint(), recallButton.getPoint(), 1, 300);
            sleepTask(300);


            tapInside(RECALL_CONFIRM_BUTTON_TL_VALUE, RECALL_CONFIRM_BUTTON_BR_VALUE, 1, 200);
            sleepTask(500);
        }
        return recallButton.isFound();
    }

private boolean hasInsideWindow() {
        Instant referenceUTC = referenceTrapTime.atZone(ZoneId.of("UTC")).toInstant();
        BearTrapHelper.WindowResult result = BearTrapHelper.calculateWindow(referenceUTC, trapPreparationTime);
        return result.getState() == BearTrapHelper.WindowState.INSIDE;
    }

private List<Integer> decodeJoinFlags() {
        String flagConfig = profile.getConfig(BEAR_TRAP_JOIN_FLAG_INT, String.class);
        List<Integer> flags = new ArrayList<>();

        if (flagConfig != null && !flagConfig.trim().isEmpty()) {
            String[] parts = flagConfig.split(",");
            for (String part : parts) {
                try {
                    int flag = Integer.parseInt(part.trim());
                    if (FormationSlots.supports(flag)) {
                        flags.add(flag);
                    }
                } catch (NumberFormatException e) {
                    logWarning(routineLogBearTrapLine("Invalid join flag value: " + part));
                }
            }
        }


        if (flags.isEmpty()) {
            flags.add(DEFAULT_JOIN_RALLY_FLAG_VALUE);
        }


        flags.sort(Integer::compareTo);

        return flags;
    }

private void enablePetsFlow() {
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        TaskListPanel.closeIfOpen(emuManager, EMULATOR_NUMBER);
        ImageSearchResultData petsButton = templateSearchHelper.locatePattern(
                GAME_HOME_PETS,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_EXTENDED_VALUE)
                        .build());

        if (!petsButton.isFound()) {
            logError(routineLogBearTrapLine("Pets button not detected to enable pets"));
            return;
        }

        tapInside(petsButton.getPoint(), petsButton.getPoint(), 1, 500);
        sleepTask(1000);


        tapInside(PET_RAZORBACK_TL_VALUE, PET_RAZORBACK_BR_VALUE, 1, 500);
        sleepTask(300);


        tapInside(PET_QUICK_USE_BUTTON_TL_VALUE, PET_QUICK_USE_BUTTON_BR_VALUE, 1, 500);
        sleepTask(300);


        tapInside(PET_USE_BUTTON_TL_VALUE, PET_USE_BUTTON_BR_VALUE, 1, 100);
        sleepTask(500);


        pressBack();
        sleepTask(300);


        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
    }

private long scanMarchTime() {
        long travelSeconds = deploymentHelper.readTravelTimeSeconds();
        if (travelSeconds > 0) {
            return travelSeconds;
        }
        Duration marchingTime = durationHelper.attemptRecognition(
                MARCH_TIME_OCR_TL_MS,
                MARCH_TIME_OCR_BR_MS,
                MARCH_TIME_OCR_MAX_RETRIES_MS,
                200L,
                null,
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);

        if (marchingTime != null) {
            return marchingTime.getSeconds();
        }

        return 0;
    }

private String readAllianceNoticeTitle() {
        return stringHelper.attemptRecognition(
                CommonGameAreas.ALLIANCE_NOTICE_TITLE.topLeft(),
                CommonGameAreas.ALLIANCE_NOTICE_TITLE.bottomRight(),
                1, 0L, CommonOCRSettings.SURVIVOR_STATUS_BUILDING_NAME_SETTINGS,
                text -> text != null, text -> text);
    }

private void closeAllianceNotice() {
        logInfo(routineLogBearTrapLine("Closing Alliance Notice before continuing"));
        tapInside(CommonGameAreas.ALLIANCE_NOTICE_CLOSE.topLeft(),
                CommonGameAreas.ALLIANCE_NOTICE_CLOSE.bottomRight(), 1, 400);
        sleepTask(500);
    }

private void dismissAllianceNoticeIfPresent() {
        for (int attempt = 1; attempt <= 2 && BearTrapAllianceMenu.isNotice(readAllianceNoticeTitle()); attempt++) {
            closeAllianceNotice();
        }
    }

private boolean reachBearTrap(int trapNumber) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            ImageSearchResultData territoryButton = findAllianceEntry(ALLIANCE_TERRITORY_BUTTON, "Territory", "territory");
            if (!territoryButton.isFound()) {
                return false;
            }

            tapInside(territoryButton.getPoint(), territoryButton.getPoint(), 1, 2000);
            if (!waitForTerritoryPage()) {
                logWarning(routineLogBearTrapLine("The Territory page did not open (attempt " + attempt
                        + "/2); " + captureFrame("territory-not-open") + "."));
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
                continue;
            }

            tapInside(SPECIAL_BUILDINGS_BUTTON_TL_VALUE, SPECIAL_BUILDINGS_BUTTON_BR_VALUE, 1, 300);

            if (!touchBearTrapGoButton(trapNumber)) {
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
                continue;
            }
            sleepTask(2000);
            // Only the world map shows that the jump happened.
            if (templateSearchHelper.locatePattern(GAME_HOME_WORLD, BearTrapAllianceMenu.ENTRY_SEARCH).isFound()) {
                return true;
            }
            logWarning(routineLogBearTrapLine("The world map did not open after going to Bear Trap " + trapNumber
                    + " (attempt " + attempt + "/2); " + captureFrame("trap-not-reached") + "."));
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
        }
        return false;
    }

private long beginOwnRally() {
        if (!ownRallyActive.compareAndSet(false, true)) {
            return 0;

        }

        logInfo(routineLogBearTrapLine("Calling own rally..."));

        dismissAllianceNoticeIfPresent();
        tapInside(BEAR_CENTER_POINT_VALUE, BEAR_CENTER_POINT_VALUE, 1, 200);
        sleepTask(500);


        ImageSearchResultData rallyButton = templateSearchHelper.locatePattern(
                BEAR_RALLY_BUTTON, RALLY_BUTTON_SEARCH);

        if (!rallyButton.isFound()) {
            logError(routineLogBearTrapLine("Rally button not detected!"));
            ownRallyActive.set(false);
            return 0;
        }

        logInfo(routineLogBearTrapLine("Entering rally menu..."));
        tapInside(rallyButton.getPoint(), rallyButton.getPoint(), 1, 200);
        sleepTask(500);


        ImageSearchResultData holdRallyButton = templateSearchHelper.locatePattern(
                RALLY_HOLD_BUTTON,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(TEMPLATE_SEARCH_RETRIES_MAX_VALUE)
                        .build());

        if (!holdRallyButton.isFound()) {
            logError(routineLogBearTrapLine("Hold Rally button not detected!"));
            ownRallyActive.set(false);
            return 0;
        }

        tapInside(holdRallyButton.getPoint(), holdRallyButton.getPoint(), 1, 200);
        sleepTask(300);


        if (!marchHelper.selectFlag(ownRallyFlag)) {
            logWarning(routineLogBearTrapLine(
                    "Configured rally formation #" + ownRallyFlag + " is unavailable; cancelling own rally"));
            pressBack();
            ownRallyActive.set(false);
            return 0;
        }


        long marchSeconds = scanMarchTime();

        if (marchSeconds == 0) {
            logError(routineLogBearTrapLine("Could not read march time from screen, defaulting to 30 seconds"));
            marchSeconds = 30;

        }

        ImageSearchResultData deploy = findDeployButton(TEMPLATE_SEARCH_RETRIES_MAX_VALUE);

        if (!deploy.isFound()) {
            logWarning(routineLogBearTrapLine("Deploy button not detected after selecting flag."));
            ownRallyActive.set(false);
            return 0;
        }

        if (!deployAndVerify(deploy, "own-rally-refused")) {
            leaveFormationScreen();
            ownRallyActive.set(false);
            return 0;
        }

        logInfo(routineLogBearTrapLine("Rally deployed finished cleanly. March time: " + marchSeconds + " seconds"));
        sampleOwnRally();
        return marchSeconds;
    }

private void sampleOwnRally() {
        if (!OWN_RALLY_SAMPLED.compareAndSet(false, true)) {
            return;
        }
        sleepTask(1000);
        logInfo(routineLogBearTrapLine("Sample of the map while the own rally is out; "
                + captureFrame("own-rally-out") + "."));
        warSamplePending = true;
        if (!joinDecision.join() && openWarScreen()) {
            sleepTask(1500);
            warSamplePending = false;
            logInfo(routineLogBearTrapLine("Sample of the War list while the own rally is out; "
                    + captureFrame("own-rally-war") + "."));
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.ANY);
        }
    }

private void cleanupFlow() {
        logInfo(routineLogBearTrapLine("Cleaning up Bear Trap state"));

        ownRallyActive.set(false);

        if (rallyResetTask != null && !rallyResetTask.isDone()) {
            rallyResetTask.cancel(false);
            logDebug(routineLogBearTrapLine("Cancelled pending rally reset task"));
        }

        if (rallyScheduler != null && !rallyScheduler.isShutdown()) {
            rallyScheduler.shutdown();
            try {
                if (!rallyScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                    rallyScheduler.shutdownNow();
                }
                logDebug(routineLogBearTrapLine("Rally scheduler shutdown finished cleanly"));
            } catch (InterruptedException e) {
                rallyScheduler.shutdownNow();
                Thread.currentThread().interrupt();
            }
        }

        requeueDisabledTasksFlow();
    }
}
