package dev.frostguard.tasks.dailies;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.MarchResourceType;
import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.TaskStateData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.helper.DeploymentHelper;
import dev.frostguard.engine.helper.IntelScreenHelper;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.engine.service.StaminaService;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.engine.service.TaskManagementService;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.tasks.lifecycle.FormationConfirmationDialog;
import dev.frostguard.tasks.lifecycle.TrekExitHintClassifier;
import dev.frostguard.vision.color.GameColors;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.IntPredicate;
import java.util.function.Supplier;
import java.util.List;

public class IntelligenceRoutine extends DelayedTask {

private static final int MIN_STAMINA_REQUIRED_FLOOR = 30;

private static final int SURVIVOR_STAMINA_COST_VALUE = 12;

private static final int JOURNEY_STAMINA_COST_VALUE = 10;

private static final int SMART_PROCESSING_MIN_IDLE_MARCHES_FOR_INTEL = 2;

private static final int MAX_INTEL_MARCH_SLOTS = 6;

private static final int MIN_INTEL_MARCH_SLOTS = 1;

private static final int SURVIVOR_BATCH_LIMIT = 2;

static final long SURVIVOR_BATCH_PAUSE_MILLIS = 20_000L;

private static final long JOURNEY_RESULT_TIMEOUT_MILLIS = 45_000L;

private static final long JOURNEY_INITIAL_RESULT_WAIT_MILLIS = 4_000L;

private static final long JOURNEY_RESULT_POLL_MILLIS = 1_000L;

/**
 * Mission popups settle after the marker tap. A fixed two-second wait plus three
 * short template retries often looked before View was drawn, or retapped an
 * in-progress pin that never shows View again.
 */
private static final long INTEL_MARKER_TAP_SETTLE_MILLIS = 1_000L;

private static final long INTEL_VIEW_POLL_TIMEOUT_MILLIS = 5_000L;

private static final long INTEL_VIEW_POLL_MILLIS = 400L;

private static final SearchConfig INTEL_MARKER_MULTI_SEARCH = SearchConfig.builder()
		.withMaxAttempts(3)
		.withDelay(200L)
		.withThreshold(90)
		.withMaxResults(10)
		.build();

private static final AreaData JOURNEY_VICTORY_CONTINUE_AREA = AreaData.of(400, 990, 658, 1038);

private static final SearchConfig INTEL_CLAIM_ALL_SEARCH = SearchConfig.builder()
		.withMaxAttempts(2)
		.withDelay(500L)
		.withThreshold(88)
		.withArea(CommonGameAreas.INTEL_CLAIM_ALL_AREA)
		.build();

private static final int INTEL_EXECUTE_BLUE_MIN_PIXELS = 800;
/**
 * A settled Execute All button covers about 19,000 fill pixels. A sample of
 * one or two thousand is a highlight or a frame that has not settled, and
 * tapping the center of that sample misses the control.
 */
private static final int INTEL_EXECUTE_FULL_BUTTON_PIXELS = 8_000;
private static final int INTEL_EXECUTE_COLOR_SAMPLES = 3;
private static final int INTEL_CLAIM_GREEN_MIN_PIXELS = 800;
private static final long INTEL_EXECUTE_ALL_SETTLE_MS = 5_000L;
private static final int INTEL_BUTTON_LOOP_LIMIT = 6;
/**
 * Wait when Execute All is still blue behind a screen its own tap opened. One
 * hour regenerates 12 stamina, so a short wait finds the same screen again.
 */
static final Duration INTEL_NOT_DISPATCHED_RETRY = Duration.ofMinutes(60);
static final Duration INTEL_COVERED_UNREAD_RETRY = Duration.ofMinutes(10);

private static final PointData MARCH_RECALL_CONFIRM_TOP_LEFT = new PointData(446, 780);

private static final PointData MARCH_RECALL_CONFIRM_BOTTOM_RIGHT = new PointData(578, 800);

private static final MarchQueueRegion[] MARCH_QUEUE_REGIONS = {
		new MarchQueueRegion(new PointData(10, 342), new PointData(435, 407)),
		new MarchQueueRegion(new PointData(10, 415), new PointData(435, 480)),
		new MarchQueueRegion(new PointData(10, 488), new PointData(435, 553)),
		new MarchQueueRegion(new PointData(10, 561), new PointData(435, 626)),
		new MarchQueueRegion(new PointData(10, 634), new PointData(435, 699)),
		new MarchQueueRegion(new PointData(10, 707), new PointData(435, 772)),
};

private boolean marchQueueLimitReached;

/** Set when Attack met a full march queue; no slot frees before it. */
private LocalDateTime marchQueueFullUntil;

/** Whether {@link #marchQueueFullUntil} is the return of a beast march sent by this visit. */
private boolean marchQueueHeldByOwnBeast;

private int inVisitMarchWaits;

private boolean deployingBeast;

private boolean deployMissRetried;

private boolean autoJoinDisabledForIntel;

/** Auto-join is off and gathering is recalled as configured, at most once per visit. */
private boolean marchesFreed;

private boolean recallGatherTroopsFlow;

private boolean useSmartProcessing;

private boolean useFlag;

private Integer flagNumber;

private boolean beastsEnabled;

private boolean fireBeastsEnabled;

private boolean survivorCampsEnabled;

private boolean explorationsEnabled;

private boolean isAutoJoinTaskEnabled;

private boolean processingTask;

private int maxIntelMarches;

private int intelMarchesRemaining;

// Changed by pernerch | Date: 2026-07-04 | Why: keep runtime Intel capacity override when march capacity drops (e.g., VIP expiry).
private Integer intelMarchCapacityOverride;

private int survivorMissionsSincePause;

private int consecutiveNoProgressCycles;

private final IntelPatternPreference intelPatternPreference = new IntelPatternPreference();

private final IntelTriedMarkers triedMarkers = new IntelTriedMarkers();

private final IntelCyclePolicy intelCyclePolicy = new IntelCyclePolicy();

private boolean viewMissSnapshotTaken;

// Changed by pernerch | Date: 2026-07-02 | Why: ensure gather and autojoin can be resumed after Intel priority handling.
private boolean shouldRequeueGatherAfterIntel;

// Changed by pernerch | Date: 2026-07-02 | Why: restore autojoin after Intel processing so helping rallies continues.
private boolean shouldRequeueAutoJoinAfterIntel;

// Changed by pernerch | Date: 2026-07-02 | Why: track beast march dispatch to keep intel rescheduling accurate.
private boolean beastMarchSent;

private boolean intelDispatchedMissions;

private final List<LocalDateTime> intelBeastReturnTimes = new ArrayList<>();

private TaskStateData autoJoinTask;

private ResilientOcrExecutor<LocalDateTime> textHelper;

private SearchConfig searchConfigMultiple = SearchConfig.builder()
			.withMaxAttempts(3)
			.withDelay(300L)
			.withThreshold(90)
			.withMaxResults(10)
			.build();

public IntelligenceRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
		super(profile, tpTask);
	}

@Override
	protected void execute() {
		intelBeastReturnTimes.clear();


		hydrateConfiguration();


		processingTask = true;
		beastMarchSent = false;
		marchesFreed = false;
		intelDispatchedMissions = false;
		// Changed by pernerch | Date: 2026-07-04 | Why: reset per-run Intel march-capacity override before processing cycle starts.
		intelMarchCapacityOverride = null;
		shouldRequeueGatherAfterIntel = false;
		shouldRequeueAutoJoinAfterIntel = false;
		survivorMissionsSincePause = 0;
		consecutiveNoProgressCycles = 0;
		intelPatternPreference.reset();
		triedMarkers.reset();
		viewMissSnapshotTaken = false;
		marchQueueFullUntil = null;
		marchQueueHeldByOwnBeast = false;
		inVisitMarchWaits = 0;
		deployingBeast = false;
		deployMissRetried = false;

		try {

		navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
		boolean dailyIntelAvailable = intelScreenHelper.enterIntelFromDailyIfAvailable();
		IntelCyclePolicy.Decision entryDecision = intelCyclePolicy.evaluateDailyAvailability(
				dailyIntelAvailable, LocalDateTime.now(), ZoneId.systemDefault());
		if (entryDecision.action() == IntelCyclePolicy.Action.WAIT_FOR_NEXT_REFRESH) {
			logInfo(routineLogIntelligenceLine("Daily sidebar has no green Intel availability evidence and no "
					+ "Intel cycle is active. Planning the next UTC Intel refresh at: "
					+ entryDecision.nextRun().format(DATETIME_FORMATTER)));
			reschedule(entryDecision.nextRun());
			processingTask = false;
			return;
		}
		if (entryDecision.action() == IntelCyclePolicy.Action.RESUME_ACTIVE_CYCLE) {
			logInfo(routineLogIntelligenceLine("Daily no longer reports new Intel, but the current cycle still "
					+ "has pending mission completion. Resuming through the Wilderness shortcut."));
			intelScreenHelper.resumeIntelCycleFromWilderness();
		}
		boolean intelMissionsDetected = hasVisibleIntelMissionFlow();
		if (!intelMissionsDetected) {
			logInfo(routineLogIntelligenceLine("Daily reported Intel, but no enabled mission marker was detected."));
			tryRescheduleFromCooldownFlow();
			processingTask = false;
			return;
		}
		if (!hasEnabledIntelMissionType()) {
			LocalDateTime retryAt = LocalDateTime.now().plusMinutes(5);
			logWarning(routineLogIntelligenceLine("Daily sidebar reports available Intel, but no Intel mission "
					+ "categories were enabled for this task snapshot. Retrying at: "
					+ retryAt.format(DATETIME_FORMATTER)));
			reschedule(retryAt);
			processingTask = false;
			return;
		}
		if (entryDecision.action() == IntelCyclePolicy.Action.START_AVAILABLE_CYCLE) {
			logInfo(routineLogIntelligenceLine("Daily sidebar visually confirmed available Intel."));
		} else {
			logInfo(routineLogIntelligenceLine("Active Intel cycle entry confirmed from Wilderness."));
		}

		initializeIntelMarchCountersFlow(resolveConfiguredIntelMarchesFlow());

		int individualMarkers = 0;
		while (processingTask) {
			releaseElapsedIntelMarchesFlow();
			if (marchQueueFullUntil != null && !marchQueueFullFlow()) {
				releaseHeldBeasts();
			}
			marchQueueLimitReached = intelMarchesRemaining <= 0
					|| marchQueueFullFlow();

			IntelPass pass = drainExecuteAndClaim();
			if (pass == IntelPass.STOP) {
				return;
			}
			if (pass == IntelPass.FREE_MARCHES) {
				freeMarchesForManualMissions();
				continue;
			}
			if (pass == IntelPass.CONTINUE) {
				individualMarkers++;
				if (individualMarkers > 12) {
					if (marchQueueFullFlow()) {
						scheduleHeldBeasts(LocalDateTime.now());
						return;
					}
					logInfo(routineLogIntelligenceLine(
							"Individual Intel processing reached its bound. Retrying Intel in 1 minute."));
					reschedule(LocalDateTime.now().plusMinutes(1));
					processingTask = false;
					return;
				}
				continue;
			}

			logInfo(routineLogIntelligenceLine(
					"Execute All stayed grey and Claim All has nothing left. Intel is finished for this visit."));
			tryRescheduleFromCooldownFlow();
			processingTask = false;
		}
		} finally {
			finalizePostIntelTaskFlow();
			if (intelDispatchedMissions) {
				refreshStaminaAfterIntel();
			}
		}

	}

private boolean hasEnabledIntelMissionType() {
		return beastsEnabled || fireBeastsEnabled || survivorCampsEnabled || explorationsEnabled;
	}

private boolean hasVisibleIntelMissionFlow() {

		if (fireBeastsEnabled && locateIntelPatternMono(
				TemplatesEnum.INTEL_FIRE_BEAST, SearchConfigConstants.DEFAULT_SINGLE)
				.isFound()) {
			return true;
		}

		if (beastsEnabled) {
			for (TemplatesEnum template : beastTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}

		if (survivorCampsEnabled) {
			for (TemplatesEnum template : survivorTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}

		if (explorationsEnabled) {
			for (TemplatesEnum template : journeyTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}

		return false;
	}

private TemplatesEnum[] beastTemplates() {
		return intelPatternPreference.order(TemplatesEnum.INTEL_BEAST_GRAYSCALE,
				TemplatesEnum.INTEL_BEAST_GRAYSCALE_FC, TemplatesEnum.INTEL_BEAST_GRAYSCALE_FC1);
	}

private TemplatesEnum[] survivorTemplates() {
		return intelPatternPreference.order(TemplatesEnum.INTEL_SURVIVOR_GRAYSCALE,
				TemplatesEnum.INTEL_SURVIVOR_GRAYSCALE_FC);
	}

private TemplatesEnum[] journeyTemplates() {
		return intelPatternPreference.order(TemplatesEnum.INTEL_JOURNEY_GRAYSCALE,
				TemplatesEnum.INTEL_JOURNEY_GRAYSCALE_FC);
	}

@Override
	protected LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.HOME;
	}

@Override
	protected boolean consumesStamina() {
		return true;
	}

@Override
	protected boolean acceptsInjections() {
		// A queued Alliance Help tap can land on the Deploy screen or close the beast panel.
		return !deployingBeast;
	}

public record MarchesAvailable(boolean available, LocalDateTime rescheduleTo) {
	}

private void tryRescheduleFromCooldownFlow() {
		int completedRewardsClaimed = redeemCompletedMissions();
		if (completedRewardsClaimed > 0) {
			logInfo(routineLogIntelligenceLine(
					"Claimed " + completedRewardsClaimed + " completed Intel reward(s) before cooldown scheduling."));
		}

		logInfo(routineLogIntelligenceLine("Zero intel items detected. Attempting to read the cooldown timer."));

		LocalDateTime cooldown = readCooldownFlow(
				CommonGameAreas.INTEL_COOLDOWN_WITH_MARKERS_OCR_AREA, "marker-map");
		if (cooldown == null) {
			logDebug(routineLogIntelligenceLine(
					"Cooldown was not readable in the marker-map banner. Trying the empty-map layout."));
			cooldown = readCooldownFlow(CommonGameAreas.INTEL_COOLDOWN_EMPTY_MAP_OCR_AREA, "empty-map");
		}

		if (cooldown == null) {
			logWarning(routineLogIntelligenceLine("Could not read cooldown timer via OCR. Planning next run in 10 minutes."));
			reschedule(LocalDateTime.now().plusMinutes(10));
			pressBack();
			return;
		}

		reschedule(cooldown);
		intelCyclePolicy.completeCycle();
		pressBack();

		logInfo(routineLogIntelligenceLine("Zero new intel detected. Planning next run task to run at: " + cooldown.format(DATETIME_FORMATTER)));
	}

private LocalDateTime readCooldownFlow(AreaData area, String layout) {
		LocalDateTime cooldown = textHelper.attemptRecognition(
				area,
				3,
				200L,
				CommonOCRSettings.INTEL_COOLDOWN_SETTINGS,
				text -> GameTimeUtils.isAcceptedFormat(IntelScreenHelper.cooldownText(text)),
				text -> LocalDateTime.now().plus(GameTimeUtils.parseDuration(IntelScreenHelper.cooldownText(text))));
		if (cooldown != null) {
			logInfo(routineLogIntelligenceLine("Cooldown timer read from " + layout + " layout."));
		}
		return cooldown;
	}

private String routineLogIntelligenceLine(String note) {
        return "IntelligenceRoutine | " + note;
    }

private MarchesAvailable inspectMarchAvailability() {
		if (useSmartProcessing) {
			return resolveMarchesAvailable();
		} else {
			boolean available = intelMarchesRemaining > 0;
			return new MarchesAvailable(available, LocalDateTime.now());
		}
	}

boolean shouldProcessBeastsFlow() {

		if (marchQueueFullFlow()) {
			logDebug(routineLogIntelligenceLine("March queue is full. Skipping Beast/Fire Beast until "
					+ marchQueueFullUntil.format(DATETIME_FORMATTER) + "."));
			marchQueueLimitReached = true;
			return false;
		}

		if (intelMarchesRemaining <= 0) {
			logInfo(routineLogIntelligenceLine("Internal Intel march counter exhausted (0/" + maxIntelMarches
					+ "). Skipping Beast/Fire Beast until marches return."));
			marchQueueLimitReached = true;
			return false;
		}


		if (useFlag && beastMarchSent) {
			logInfo(routineLogIntelligenceLine("Beast march already sent (flag mode), skipping beast search."));
			return false;
		}

		return true;
	}

private boolean seekAndProcessGrayscale(TemplatesEnum template, Consumer<ImageSearchResultData> processMethod) {
		logDebug(routineLogIntelligenceLine("Scanning for grayscale template '" + template + "'"));
		List<ImageSearchResultData> hits = locateIntelPatternsMono(template, INTEL_MARKER_MULTI_SEARCH);
		if (hits.isEmpty()) {
			logDebug(routineLogIntelligenceLine("Grayscale template not detected: " + template));
			return false;
		}

		ImageSearchResultData result = triedMarkers.firstUntouched(hits);
		if (result == null) {
			logInfo(routineLogIntelligenceLine("All " + hits.size() + " " + template
					+ " marker(s) were already tried this visit. Skipping retaps."));
			return false;
		}

		logInfo(routineLogIntelligenceLine("Grayscale template detected: " + template
				+ " @(" + result.getPoint().getX() + "," + result.getPoint().getY()
				+ "); candidates=" + hits.size()));
		triedMarkers.mark(result.getPoint());
		processMethod.accept(result);
		return true;
	}

private MarchesAvailable resolveMarchesAvailable() {
		List<MarchSlotState> slots = marchHelper.readMarchQueue();
		return resolveMarchesAvailable(slots);
	}

private MarchesAvailable resolveMarchesAvailable(List<MarchSlotState> slots) {
		IntelMarchAvailabilityPolicy.Decision decision = IntelMarchAvailabilityPolicy.assess(slots);
		if (slots.isEmpty()) {
			logWarning(routineLogIntelligenceLine(
					"March queue could not be read. Treating capacity as occupied and retrying in 5 minutes."));
			return new MarchesAvailable(false, LocalDateTime.now().plus(decision.retryDelay()));
		}

		if (decision.available()) {
			logInfo(routineLogIntelligenceLine(
					"Shared March Queue reader found " + decision.idleCount() + " idle slot(s)."));
			return new MarchesAvailable(true, null);
		}

		LocalDateTime now = LocalDateTime.now();
		LocalDateTime retryAt = now.plus(decision.retryDelay());
		if (decision.exactRelease()) {
			logInfo(routineLogIntelligenceLine(
					"No idle slots. Earliest exact returning-march release: " + retryAt));
			return new MarchesAvailable(false, retryAt);
		}

		logInfo(routineLogIntelligenceLine(
				"No idle slot or exact release countdown. Retrying in 5 minutes; lower-bound attack, rally, "
						+ "and gather timers are not treated as slot-free times."));
		return new MarchesAvailable(false, retryAt);
	}

enum ExecuteAllState {
		ABSENT,
		ACTIVE,
		EXHAUSTED,
		UNKNOWN
	}

private int redeemCompletedMissions() {
		intelScreenHelper.ensureOnIntelScreen();
		logInfo(routineLogIntelligenceLine("Scanning for completed missions to claim."));
		if (!claimAllIsActive()) {
			logDebug(routineLogIntelligenceLine(
					"Claim All is grey, so there is nothing to collect."));
			return 0;
		}
		ImageSearchResultData claimAll = locateClaimAllButton();
		if (!claimAll.isFound()) {
			AreaData fill = CommonGameAreas.INTEL_CLAIM_BUTTON_FILL;
			claimAll = new ImageSearchResultData(true, new PointData(
					(fill.topLeft().getX() + fill.bottomRight().getX()) / 2,
					(fill.topLeft().getY() + fill.bottomRight().getY()) / 2),
					1.0);
			logInfo(routineLogIntelligenceLine(
					"Claim All is green. Tapping the button center because its label was not matched."));
		}
		return redeemAllCompletedMissions(claimAll);
	}

private boolean claimAllIsActive() {
		return readClaimAll() == ClaimRead.ACTIVE;
	}

private enum ClaimRead {
		ACTIVE,
		INACTIVE,
		UNKNOWN
	}

private ClaimRead readClaimAll() {
		BufferedImage frame = captureIntelFrame("claim-all color");
		if (frame == null) {
			return ClaimRead.UNKNOWN;
		}
		int green = countPixels(frame, CommonGameAreas.INTEL_CLAIM_BUTTON_FILL, GameColors::isIntelClaimGreen);
		int grey = countPixels(frame, CommonGameAreas.INTEL_CLAIM_BUTTON_FILL, GameColors::isIntelExecuteGrey);
		logDebug(routineLogIntelligenceLine(
				"Intel Claim All colors green=" + green + " grey=" + grey));
		if (green >= INTEL_CLAIM_GREEN_MIN_PIXELS && green > grey) {
			return ClaimRead.ACTIVE;
		}
		return ClaimRead.INACTIVE;
	}

private ImageSearchResultData locateClaimAllButton() {
		ImageSearchResultData claimAll = templateSearchHelper.locatePattern(
				TemplatesEnum.INTEL_CLAIM_ALL, INTEL_CLAIM_ALL_SEARCH);
		if (claimAll.isFound()) {
			return claimAll;
		}
		return templateSearchHelper.locatePattern(
				TemplatesEnum.INTEL_CLAIM_ALL_DUAL, INTEL_CLAIM_ALL_SEARCH);
	}

private record ExecuteAllRead(ExecuteAllState state, PointData tap) {
	}

private IntelPass drainExecuteAndClaim() {
		intelScreenHelper.ensureOnIntelScreen();
		for (int pass = 1; pass <= INTEL_BUTTON_LOOP_LIMIT; pass++) {
			ExecuteAllRead executeAll = readExecuteAll();
			ClaimRead claimAll = readClaimAll();
			if (claimAll == ClaimRead.UNKNOWN) {
				logInfo(routineLogIntelligenceLine(
						"Claim All color could not be read. Retrying Intel in 1 minute."));
				reschedule(LocalDateTime.now().plusMinutes(1));
				processingTask = false;
				return IntelPass.STOP;
			}
			boolean markersVisible = executeAll.state() != ExecuteAllState.ACTIVE
					&& hasVisibleIntelMissionFlow();
			IntelDispatch dispatch = chooseIntelDispatch(
					executeAll.state(), markersVisible, claimAll == ClaimRead.ACTIVE);
			if (dispatch == IntelDispatch.REREAD && intelDispatchedMissions) {
				return leaveCoveredExecuteAll();
			}
			if (dispatch == IntelDispatch.REREAD) {
				logInfo(routineLogIntelligenceLine(
						"Execute All color could not be read. Retrying Intel in 1 minute."));
				reschedule(LocalDateTime.now().plusMinutes(1));
				processingTask = false;
				return IntelPass.STOP;
			}
			if (dispatch == IntelDispatch.CLAIM) {
				// Completed pins still match mission templates; Claim All first avoids
				// tapping checked markers that only open Rewards and never show View.
				logInfo(routineLogIntelligenceLine(
						"Intel Claim All is green. Collecting completed missions before manual markers."));
				if (redeemCompletedMissions() <= 0) {
					logWarning(routineLogIntelligenceLine(
							"Claim All looked green but no completed missions were collected."));
					return IntelPass.FINISHED;
				}
				return IntelPass.CONTINUE;
			}
			if (mustFreeMarches(dispatch, marchesFreed)) {
				return IntelPass.FREE_MARCHES;
			}
			if (dispatch == IntelDispatch.MANUAL) {
				logInfo(routineLogIntelligenceLine(
						"Intel markers are on the map and Execute All is not blue. Processing them individually."));
				processOneManualMarker();
				if (!processingTask) {
					return IntelPass.STOP;
				}
				return IntelPass.CONTINUE;
			}

			boolean acted = false;
			if (dispatch == IntelDispatch.EXECUTE_ALL) {
				logInfo(routineLogIntelligenceLine(
						"Intel Execute All is blue. Dispatching remaining map missions with one action."));
				intelDispatchedMissions = true;
				tapInside(new ImageSearchResultData(true, executeAll.tap(), 1.0));
				sleepTask(INTEL_EXECUTE_ALL_SETTLE_MS);
				acted = true;
			} else {
				logInfo(routineLogIntelligenceLine("Intel Execute All is grey."));
			}

			claimAll = readClaimAll();
			if (claimAll == ClaimRead.UNKNOWN) {
				logInfo(routineLogIntelligenceLine(
						"Claim All color could not be read. Retrying Intel in 1 minute."));
				reschedule(LocalDateTime.now().plusMinutes(1));
				processingTask = false;
				return IntelPass.STOP;
			}
			if (claimAll == ClaimRead.INACTIVE) {
				logDebug(routineLogIntelligenceLine(
						"Claim All is grey, so there is nothing to collect."));
			} else if (redeemCompletedMissions() > 0) {
				acted = true;
			}

			if (!acted) {
				return IntelPass.FINISHED;
			}
		}

		logWarning(routineLogIntelligenceLine(
				"Intel Execute All and Claim All were still active after " + INTEL_BUTTON_LOOP_LIMIT + " passes."));
		processingTask = false;
		return IntelPass.STOP;
	}

/**
 * The tap on Execute All can open a screen over the Intel map instead of
 * dispatching, which hides the button from every later read. Close that screen
 * and decide from the uncovered button.
 */
private IntelPass leaveCoveredExecuteAll() {
		String snapshot = TaskDiagnosticSnapshots.capture(
				emuManager, EMULATOR_NUMBER, "intel", "execute-all-covered", profile);
		pressBack();
		sleepTask(1_000);
		intelScreenHelper.ensureOnIntelScreen();
		return settleCoveredExecuteAll(readExecuteAll().state(), snapshot, LocalDateTime.now())
				? IntelPass.CONTINUE
				: IntelPass.STOP;
	}

/** Returns true when the uncovered button lets this visit continue; otherwise schedules the retry. */
boolean settleCoveredExecuteAll(ExecuteAllState uncovered, String snapshot, LocalDateTime now) {
		if (uncovered == ExecuteAllState.EXHAUSTED) {
			logInfo(routineLogIntelligenceLine(
					"Execute All was covered after the tap and is grey once uncovered. Continuing this visit. "
							+ snapshot));
			return true;
		}
		boolean stillBlue = uncovered == ExecuteAllState.ACTIVE;
		LocalDateTime retryAt = now.plus(stillBlue ? INTEL_NOT_DISPATCHED_RETRY : INTEL_COVERED_UNREAD_RETRY);
		logWarning(routineLogIntelligenceLine((stillBlue
				? "Execute All opened another screen and is still blue behind it, so missions remain. "
						+ "Too little stamina for the total cost is the likely reason, but it was not read. "
				: "Execute All was covered after the tap and could not be read once uncovered. ")
				+ "Fallback retry at " + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot));
		reschedule(retryAt);
		processingTask = false;
		return false;
	}

/**
 * A blue Execute All is one tap. Green Claim All is collected before any
 * manual marker work so completed pins are not tapped again. Markers still
 * on the map mean Intel is available even when Execute All is missing or not
 * blue, which is how younger accounts are processed one bubble at a time. A
 * grey Execute All with no markers and nothing to claim ends the visit.
 */
static IntelDispatch chooseIntelDispatch(
		ExecuteAllState color, boolean markersVisible, boolean claimActive) {
		if (color == ExecuteAllState.ACTIVE) {
			return IntelDispatch.EXECUTE_ALL;
		}
		if (claimActive) {
			return IntelDispatch.CLAIM;
		}
		if (markersVisible) {
			return IntelDispatch.MANUAL;
		}
		if (color == ExecuteAllState.EXHAUSTED) {
			return IntelDispatch.FINISHED;
		}
		return IntelDispatch.REREAD;
	}

/** Execute All needs no marches, so only missions sent one by one compete with auto-join and gathering. */
static boolean mustFreeMarches(IntelDispatch dispatch, boolean alreadyFreed) {
		return dispatch == IntelDispatch.MANUAL && !alreadyFreed;
	}

private void freeMarchesForManualMissions() {
		marchesFreed = true;
		autoJoinTask = TaskManagementService.shared().lookupTaskState(profile.getId(),
				TpDailyTaskEnum.ALLIANCE_AUTOJOIN.getId());
		isAutoJoinTaskEnabled = autoJoinTask != null;
		if (!autoJoinDisabledForIntel && isAutoJoinTaskEnabled && autoJoinTask.isScheduled()) {
			logInfo(routineLogIntelligenceLine("Auto-join is enabled and scheduled, proceeding to disable it."));
			autoJoinDisabledForIntel = allianceHelper.disableAutoJoin();
			if (!autoJoinDisabledForIntel) {
				logDebug(routineLogIntelligenceLine("Could not disable auto-join, proceeding anyway."));
			} else {
				shouldRequeueAutoJoinAfterIntel = true;
			}
		}

		if (!useSmartProcessing || recallGatherTroopsFlow) {
			navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
			logInfo(routineLogIntelligenceLine("Intel gather-priority mode active (smart=" + useSmartProcessing
					+ ", recall=" + recallGatherTroopsFlow + "). Recalling all gather troops..."));
			recallGatherTroopsFlow();
			shouldRequeueGatherAfterIntel = true;
			logInfo(routineLogIntelligenceLine("All gather troops recalled. Proceeding with intel processing."));
		} else {
			logInfo(routineLogIntelligenceLine(
					"Smart processing keeps gathering marches out; march capacity will be checked at deployment."));
		}
	}

private boolean processOneManualMarker() {
		if (shouldProcessBeastsFlow() && handleBeastIntel() && (!processingTask || !marchQueueFullFlow())) {
			return true;
		}
		if (survivorCampsEnabled) {
			for (TemplatesEnum template : survivorTemplates()) {
				if (seekAndProcessGrayscale(template, this::handleSurvivor)) {
					return true;
				}
			}
		}
		if (explorationsEnabled) {
			for (TemplatesEnum template : journeyTemplates()) {
				if (seekAndProcessGrayscale(template, this::handleJourney)) {
					return true;
				}
			}
		}
		if (marchQueueFullUntil != null) {
			return awaitHeldBeasts(LocalDateTime.now());
		}
		logInfo(routineLogIntelligenceLine(
				"Intel markers stayed unprocessed. Retrying Intel in 1 minute."));
		reschedule(LocalDateTime.now().plusMinutes(1));
		processingTask = false;
		return false;
	}

/** Returns true when this visit waited for an own beast march and can go on. */
boolean awaitHeldBeasts(LocalDateTime now) {
		if (!marchQueueFullUntil.isAfter(now)) {
			releaseHeldBeasts();
			return true;
		}
		if (!IntelMarchAvailabilityPolicy.waitsInVisit(
				now, marchQueueFullUntil, marchQueueHeldByOwnBeast, inVisitMarchWaits)) {
			scheduleHeldBeasts(now);
			return false;
		}
		inVisitMarchWaits++;
		long waitMillis = Duration.between(now, marchQueueFullUntil).toMillis() + 1;
		logInfo(routineLogIntelligenceLine("Waiting " + (waitMillis / 1000)
				+ "s for this visit's beast march to return (wait " + inVisitMarchWaits + "/"
				+ IntelMarchAvailabilityPolicy.MAX_IN_VISIT_WAITS + ")."));
		sleepTask(waitMillis);
		releaseHeldBeasts();
		return true;
	}

private void releaseHeldBeasts() {
		marchQueueFullUntil = null;
		marchQueueHeldByOwnBeast = false;
	}

private void scheduleHeldBeasts(LocalDateTime now) {
		LocalDateTime retryAt = IntelMarchAvailabilityPolicy.heldBeastRetry(now, marchQueueFullUntil);
		logInfo(routineLogIntelligenceLine("Only Beast missions remain and the march queue is full. "
				+ "Retrying Intel at " + retryAt.format(DATETIME_FORMATTER) + "."));
		reschedule(retryAt);
		processingTask = false;
	}

private enum IntelPass {
		CONTINUE, FREE_MARCHES, FINISHED, STOP
	}

enum IntelDispatch {
		EXECUTE_ALL, CLAIM, MANUAL, FINISHED, REREAD
	}

private ExecuteAllRead readExecuteAll() {
		ExecuteAllRead latest = new ExecuteAllRead(ExecuteAllState.UNKNOWN, null);
		for (int sample = 1; sample <= INTEL_EXECUTE_COLOR_SAMPLES; sample++) {
			latest = sampleExecuteAll();
			if (latest.state() != ExecuteAllState.UNKNOWN) {
				return latest;
			}
			if (sample < INTEL_EXECUTE_COLOR_SAMPLES) {
				logDebug(routineLogIntelligenceLine(
						"Execute All fill was incomplete. Rechecking before deciding."));
				sleepTask(700);
			}
		}
		return latest;
	}

/**
 * A full blue fill is tappable. A full grey fill with no blue means the
 * missions are gone. Anything thinner stays unread so a settling frame cannot
 * finish the visit or become a tap target.
 */
static ExecuteAllState classifyExecuteAllFill(int bluePixels, int greyPixels) {
		if (bluePixels >= INTEL_EXECUTE_FULL_BUTTON_PIXELS) {
			return ExecuteAllState.ACTIVE;
		}
		if (greyPixels >= INTEL_EXECUTE_FULL_BUTTON_PIXELS
				&& bluePixels < INTEL_EXECUTE_BLUE_MIN_PIXELS) {
			return ExecuteAllState.EXHAUSTED;
		}
		return ExecuteAllState.UNKNOWN;
	}

private ExecuteAllRead sampleExecuteAll() {
		BufferedImage frame = captureIntelFrame("execute-all color");
		if (frame == null) {
			return new ExecuteAllRead(ExecuteAllState.UNKNOWN, null);
		}
		AreaData area = CommonGameAreas.INTEL_EXECUTE_ALL_AREA;
		int x1 = Math.max(0, area.topLeft().getX());
		int y1 = Math.max(0, area.topLeft().getY());
		int x2 = Math.min(frame.getWidth() - 1, area.bottomRight().getX());
		int y2 = Math.min(frame.getHeight() - 1, area.bottomRight().getY());
		int blue = 0;
		int grey = 0;
		int minX = x2;
		int minY = y2;
		int maxX = x1;
		int maxY = y1;
		for (int y = y1; y <= y2; y++) {
			for (int x = x1; x <= x2; x++) {
				int rgb = frame.getRGB(x, y);
				if (GameColors.isIntelExecuteBlue(rgb)) {
					blue++;
					minX = Math.min(minX, x);
					minY = Math.min(minY, y);
					maxX = Math.max(maxX, x);
					maxY = Math.max(maxY, y);
				} else if (GameColors.isIntelExecuteGrey(rgb)) {
					grey++;
				}
			}
		}
		ExecuteAllState state = classifyExecuteAllFill(blue, grey);
		logInfo(routineLogIntelligenceLine(
				"Intel Execute All colors blue=" + blue + " grey=" + grey));
		if (state != ExecuteAllState.ACTIVE) {
			return new ExecuteAllRead(state, null);
		}
		return new ExecuteAllRead(ExecuteAllState.ACTIVE,
				new PointData((minX + maxX) / 2, (minY + maxY) / 2));
	}

private BufferedImage captureIntelFrame(String context) {
		try {
			return ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER));
		} catch (RuntimeException ex) {
			logDebug(routineLogIntelligenceLine(
					"Intel frame capture failed for " + context + ": " + ex.getMessage()));
			return null;
		}
	}

private int countPixels(BufferedImage image, AreaData area, IntPredicate matcher) {
		int count = 0;
		int x1 = Math.max(0, area.topLeft().getX());
		int y1 = Math.max(0, area.topLeft().getY());
		int x2 = Math.min(image.getWidth() - 1, area.bottomRight().getX());
		int y2 = Math.min(image.getHeight() - 1, area.bottomRight().getY());
		for (int y = y1; y <= y2; y++) {
			for (int x = x1; x <= x2; x++) {
				if (matcher.test(image.getRGB(x, y))) {
					count++;
				}
			}
		}
		return count;
	}

private int redeemAllCompletedMissions(ImageSearchResultData claimAll) {
		return IntelClaimAll.collect(new IntelClaimAll.Host() {
			@Override
			public int completedMarkers() {
				return templateSearchHelper.locateAllPatterns(
						TemplatesEnum.INTEL_COMPLETED, searchConfigMultiple).size();
			}

			@Override
			public void tapClaimAll() {
				tapInside(claimAll);
				sleepTask(1_500);
				tapInside(new PointData(700, 1270), new PointData(710, 1280), 6, 250);
				sleepTask(1_000);
			}

			@Override
			public boolean claimAllActive() {
				return claimAllIsActive();
			}

			@Override
			public int claimIndividually() {
				return redeemCompletedMissionsIndividually();
			}

			@Override
			public void info(String message) {
				logInfo(routineLogIntelligenceLine(message));
			}

			@Override
			public void warn(String message) {
				logWarning(routineLogIntelligenceLine(message));
			}
		});
	}

private int redeemCompletedMissionsIndividually() {
		int claimedRewards = 0;

		for (int i = 0; i < 2; i++) {
			logDebug(routineLogIntelligenceLine("Scanning for completed missions. Attempt " + (i + 1) + "."));
			List<ImageSearchResultData> completed = templateSearchHelper.locateAllPatterns(
					TemplatesEnum.INTEL_COMPLETED,
					searchConfigMultiple);

			if (completed.isEmpty()) {
				logDebug(routineLogIntelligenceLine("Zero completed missions detected on attempt " + (i + 1) + "."));
				break;
			}

			logInfo(routineLogIntelligenceLine("Detected " + completed.size() + " completed missions. Collecting them now."));

			for (ImageSearchResultData completedMission : completed) {
				tapInside(completedMission);
				claimedRewards++;
				sleepTask(500);
				tapInside(new PointData(700, 1270), new PointData(710, 1280), 3, 100);
				sleepTask(500);
			}
		}

		return claimedRewards;
	}

private void requeueGatherTasksFlow() {
		logInfo(routineLogIntelligenceLine("Re-queueing gather tasks after Intel completion..."));


		TaskQueue queue = dev.frostguard.engine.service.ScheduleService.obtain().getCoordinator().getQueue(profile.getId());
		if (queue == null) {
			logError(routineLogIntelligenceLine("Could not access task queue for profile " + profile.getName()));
			return;
		}


		if (profile.getConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, Boolean.class)) {
			queue.runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
			logInfo(routineLogIntelligenceLine("Re-queued Gather Resources task"));
		}

		sleepTask(500);
	}

private void requeueAutoJoinTaskFlow() {
		if (!isAutoJoinTaskEnabled || autoJoinTask == null) {
			return;
		}

		Boolean autoJoinEnabled = profile.getConfig(ConfigurationKeyEnum.ALLIANCE_AUTOJOIN_BOOL, Boolean.class);
		if (!Boolean.TRUE.equals(autoJoinEnabled)) {
			return;
		}

		TaskQueue queue = dev.frostguard.engine.service.ScheduleService.obtain().getCoordinator().getQueue(profile.getId());
		if (queue == null) {
			logError(routineLogIntelligenceLine("Could not access task queue to re-queue autojoin for profile " + profile.getName()));
			return;
		}

		queue.runNow(TpDailyTaskEnum.ALLIANCE_AUTOJOIN, true);
		logInfo(routineLogIntelligenceLine("Re-queued Alliance Autojoin task after Intel completion."));
	}

private void refreshStaminaAfterIntel() {
		logInfo(routineLogIntelligenceLine(
				"Reading stamina after Intel. Execute All spends a variable amount, so the stored count is reread from the HUD."));
		try {
			navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
			staminaHelper.updateStaminaFromHud();
		} catch (RuntimeException ex) {
			TaskControlSignals.rethrowControlSignal(ex);
			logInfo(routineLogIntelligenceLine(
					"Stamina could not be reread after Intel: " + ex.getMessage()));
		}
	}

private void finalizePostIntelTaskFlow() {
		if (shouldRequeueGatherAfterIntel) {
			requeueGatherTasksFlow();
		}

		if (shouldRequeueAutoJoinAfterIntel) {
			requeueAutoJoinTaskFlow();
		}

		autoJoinDisabledForIntel = false;
		shouldRequeueGatherAfterIntel = false;
		shouldRequeueAutoJoinAfterIntel = false;
	}

private void recallGatherTroopsFlow() {
		int maxRetries = 120;

		int attempt = 0;

		logInfo(routineLogIntelligenceLine("Recalling all gather troops to the city..."));
		SearchConfig marchStatusSearchConfig = SearchConfig.builder()
				.withThreshold(90)
				.withMaxAttempts(5)
				.withDelay(200L)
				.build();

		while (attempt < maxRetries) {
			attempt++;
			ImageSearchResultData returningArrow = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
					marchStatusSearchConfig);
			ImageSearchResultData marchView = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_VIEW_BUTTON,
					marchStatusSearchConfig);
			ImageSearchResultData marchSpeedup = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_SPEEDUP_BUTTON,
					marchStatusSearchConfig);

			boolean foundReturning = returningArrow != null && returningArrow.isFound();
			boolean foundView = marchView != null && marchView.isFound();
			boolean foundSpeedup = marchSpeedup != null && marchSpeedup.isFound();

			logDebug(routineLogIntelligenceLine(String.format(
					"recallGatherTroopsFlow status => returning:%b view:%b speedup:%b (attempt %d)",
					foundReturning, foundView, foundSpeedup, attempt)));

			if (!foundReturning && !foundView && !foundSpeedup) {
				// Changed by pernerch | Date: 2026-07-04 | Why: replace hard-coded march ceiling with configured/adjusted runtime capacity.
				int configuredMarches = resolveConfiguredIntelMarchesFlow();
				int idleMarches = countIdleMarchesFlow();
				if (idleMarches >= configuredMarches) {
					logInfo(routineLogIntelligenceLine("Zero march indicators detected and all marches are idle ("
							+ idleMarches + "/" + configuredMarches + "). Recall is complete."));
					return;
				}

				int vipAdjustedMarches = Math.max(MIN_INTEL_MARCH_SLOTS, configuredMarches - 1);
				// Changed by pernerch | Date: 2026-07-04 | Why: treat configured-1 idle marches with zero indicators as possible VIP slot expiry.
				if (configuredMarches > MIN_INTEL_MARCH_SLOTS && idleMarches == vipAdjustedMarches) {
					applyIntelMarchCapacityOverrideFlow(vipAdjustedMarches,
							"No recall/view/speedup indicators and only " + idleMarches + "/" + configuredMarches
									+ " marches idle, possibly VIP expired.");
					logInfo(routineLogIntelligenceLine("Recall treated as complete with adjusted Intel march capacity "
							+ vipAdjustedMarches + "/" + configuredMarches + "."));
					return;
				}

				logWarning(routineLogIntelligenceLine(
						"Zero recall/view/speedup indicators detected, but only " + idleMarches +
						"/" + configuredMarches + " marches are idle. Retrying recall to avoid false success."));
				sleepTask(600);
				continue;
			}

			if (foundReturning) {
				logInfo(routineLogIntelligenceLine("Returning arrow detected - attempting to tap recall button"));
				tapInside(returningArrow.getPoint(), returningArrow.getPoint(), 1, 300);
				tapInside(new PointData(446, 780), new PointData(578, 800), 1, 200);
			}

			if (foundView || foundSpeedup) {
				logInfo(routineLogIntelligenceLine("Troops are still marching - waiting for them to return"));
				sleepTask(1000);
			}

			sleepTask(200);
		}

		logError(routineLogIntelligenceLine("recallGatherTroopsFlow exceeded max attempts (" + maxRetries + "), exiting to avoid deadlock"));
	}

	// Changed by pernerch | Date: 2026-07-02 | Why: keep detection and recall click in the same
	// tab-open cycle so a found recall button can be acted on immediately without UI drift.
	private TabRecallResult inspectAndRecallForTabFlow(boolean cityTab, SearchConfig searchConfig) {
		int tapped = 0;
		marchHelper.openLeftMenuSection(cityTab);
		sleepTask(350);
		try {
			ImageSearchResultData returningArrow = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
					searchConfig);
			ImageSearchResultData marchView = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_VIEW_BUTTON,
					searchConfig);
			ImageSearchResultData marchSpeedup = locatePatternWithMonoFallback(
					TemplatesEnum.MARCHES_AREA_SPEEDUP_BUTTON,
					searchConfig);

			// Changed by pernerch | Date: 2026-07-02 | Why: gather recall must act on the full set
			// of visible recall buttons in the opened tab instead of repeatedly probing one button.
			if (returningArrow != null && returningArrow.isFound()) {
				List<ImageSearchResultData> recallButtons = locateAllPatternsWithMonoFallback(
						TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
						SearchConfig.builder()
								.withThreshold(searchConfig.getThreshold())
								.withMaxAttempts(searchConfig.getMaxAttempts())
								.withDelay(searchConfig.getDelayBetweenAttempts())
								.withMaxResults(6)
								.build());

				Map<String, ImageSearchResultData> uniqueRecallButtons = new LinkedHashMap<>();
				for (ImageSearchResultData recallButton : recallButtons) {
					if (recallButton != null && recallButton.isFound()) {
						String key = recallButton.getPoint().getX() + ":" + recallButton.getPoint().getY();
						uniqueRecallButtons.putIfAbsent(key, recallButton);
					}
				}

				for (ImageSearchResultData recallButton : uniqueRecallButtons.values()) {
					tapInside(recallButton.getPoint(), recallButton.getPoint(), 1, 300);
					tapInside(new PointData(446, 780), new PointData(578, 800), 1, 200);
					sleepTask(500);
					tapped++;
				}
			} else if (marchView != null && marchView.isFound() || marchSpeedup != null && marchSpeedup.isFound()) {
				List<GatherMarchCandidate> visibleRows = collectVisibleGatherRowsForRecallFlow();
				for (GatherMarchCandidate row : visibleRows) {
					if (tapGatherRowThenRecallFlow(row, searchConfig)) {
						tapped++;
					}
				}
			}

			return new TabRecallResult(new MarchStatusShape(
					returningArrow != null && returningArrow.isFound(),
					marchView != null && marchView.isFound(),
					marchSpeedup != null && marchSpeedup.isFound()), tapped);
		} finally {
			marchHelper.closeLeftMenu();
		}
	}

private record MarchStatusShape(boolean hasRecallButton, boolean hasViewButton, boolean hasSpeedupButton) {
	}

private record TabRecallResult(MarchStatusShape status, int tappedButtons) {
	}

private boolean tapGatherRowThenRecallFlow(GatherMarchCandidate candidate, SearchConfig searchConfig) {
		tapInside(candidate.rowPoint(), candidate.rowPoint(), 1, 300);
		sleepTask(350);

		ImageSearchResultData recallButton = locatePatternWithMonoFallback(
				TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
				SearchConfig.builder()
						.withThreshold(searchConfig.getThreshold())
						.withMaxAttempts(searchConfig.getMaxAttempts())
						.withDelay(searchConfig.getDelayBetweenAttempts())
						.build());

		if (recallButton == null || !recallButton.isFound()) {
			return false;
		}

		tapInside(recallButton.getPoint(), recallButton.getPoint(), 1, 300);
		tapInside(MARCH_RECALL_CONFIRM_TOP_LEFT, MARCH_RECALL_CONFIRM_BOTTOM_RIGHT, 1, 200);
		sleepTask(500);
		return true;
	}

private List<GatherMarchCandidate> collectVisibleGatherRowsForRecallFlow() {
		return marchHelper.readVisibleMarchQueue().stream()
				.filter(MarchSlotState::isGather)
				.map(this::gatherCandidateFromSlot)
				.filter(java.util.Objects::nonNull)
				.sorted(Comparator.comparing(GatherMarchCandidate::returnAt).reversed())
				.toList();
	}

	private ImageSearchResultData locatePatternWithMonoFallback(TemplatesEnum template, SearchConfig searchConfig) {
		ImageSearchResultData result = templateSearchHelper.locatePattern(template, searchConfig);
		if (result != null && result.isFound()) {
			return result;
		}
		return templateSearchHelper.locatePatternMono(template, searchConfig);
	}

	private List<ImageSearchResultData> locateAllPatternsWithMonoFallback(TemplatesEnum template, SearchConfig searchConfig) {
		List<ImageSearchResultData> results = templateSearchHelper.locateAllPatterns(template, searchConfig);
		if (results != null && !results.isEmpty()) {
			return results;
		}
		return templateSearchHelper.locateAllPatternsMono(template, searchConfig);
	}

private int recallDuplicateGatherMarchesForSmartProcessingFlow() {
		int recalled = 0;

		while (recalled < MARCH_QUEUE_REGIONS.length) {
			marchHelper.openLeftMenuSection(false);
			try {
				List<MarchSlotState> slots = marchHelper.readVisibleMarchQueue();
				if (countIdleMarchesFlow(slots) >= SMART_PROCESSING_MIN_IDLE_MARCHES_FOR_INTEL) {
					break;
				}

				GatherMarchCandidate candidate = findLongestDuplicateGatherMarchFlow(slots);
				if (candidate == null || !recallGatherMarchByQueueFromOpenPanelFlow(candidate.queueIndex())) {
					break;
				}
				recalled++;
			} finally {
				marchHelper.closeLeftMenu();
			}
			sleepTask(250);
		}

		return recalled;
	}

private GatherMarchCandidate findLongestDuplicateGatherMarchFlow(List<MarchSlotState> slots) {
		Map<MarchResourceType, List<GatherMarchCandidate>> groupedByType = slots
				.stream()
				.filter(MarchSlotState::isGather)
				.map(this::gatherCandidateFromSlot)
				.filter(java.util.Objects::nonNull)
				.collect(java.util.stream.Collectors.groupingBy(GatherMarchCandidate::type));

		List<GatherMarchCandidate> duplicates = new ArrayList<>();
		for (List<GatherMarchCandidate> candidates : groupedByType.values()) {
			if (candidates.size() >= 2) {
				duplicates.addAll(candidates);
			}
		}

		if (duplicates.isEmpty()) {
			logInfo(routineLogIntelligenceLine("Smart processing found no duplicate gather marches to recall."));
			return null;
		}

		GatherMarchCandidate selected = duplicates.stream()
				.max(Comparator.comparing(GatherMarchCandidate::returnAt))
				.orElse(null);

		if (selected != null) {
			logInfo(routineLogIntelligenceLine("Smart processing selected duplicate "
					+ selected.type().name().toLowerCase()
					+ " gather march on queue #" + (selected.queueIndex() + 1)
					+ " with longest return time for recall."));
		}

		return selected;
	}

private boolean recallGatherMarchByQueueFromOpenPanelFlow(int queueIndex) {
		List<ImageSearchResultData> recallButtons = templateSearchHelper.locateAllPatterns(
				TemplatesEnum.MARCHES_AREA_RECALL_BUTTON,
				SearchConfig.builder()
						.withArea(new AreaData(MARCH_QUEUE_REGIONS[0].topLeft(), MARCH_QUEUE_REGIONS[MARCH_QUEUE_REGIONS.length - 1].bottomRight()))
						.withMaxAttempts(3)
						.withDelay(3)
						.withMaxResults(MARCH_QUEUE_REGIONS.length)
						.build());

		if (recallButtons.isEmpty()) {
			return false;
		}

		int targetRowCenterY = (MARCH_QUEUE_REGIONS[queueIndex].topLeft().getY() + MARCH_QUEUE_REGIONS[queueIndex].bottomRight().getY()) / 2;
		ImageSearchResultData bestRowButton = recallButtons.stream()
				.min(Comparator.comparingInt(button -> Math.abs(button.getPoint().getY() - targetRowCenterY)))
				.orElse(null);

		if (bestRowButton == null) {
			return false;
		}

		tapInside(bestRowButton.getPoint(), bestRowButton.getPoint(), 1, 200);
		tapInside(MARCH_RECALL_CONFIRM_TOP_LEFT, MARCH_RECALL_CONFIRM_BOTTOM_RIGHT, 1, 200);
		logInfo(routineLogIntelligenceLine("Recalled gather march from queue #" + (queueIndex + 1)
				+ " for smart Intel prioritization."));
		return true;
	}

private int countIdleMarchesFlow() {
		return countIdleMarchesFlow(marchHelper.readMarchQueue());
}

private int countIdleMarchesFlow(List<MarchSlotState> slots) {
		if (slots.isEmpty()) {
			logWarning(routineLogIntelligenceLine("Could not classify march slots while counting idle capacity."));
			return 0;
		}
		return (int) slots.stream().filter(MarchSlotState::isIdle).count();
}

private GatherMarchCandidate gatherCandidateFromSlot(MarchSlotState slot) {
		int queueIndex = slot.slot() - 1;
		MarchResourceType resource = slot.resourceType();
		if (queueIndex < 0 || queueIndex >= MARCH_QUEUE_REGIONS.length
				|| resource == null || resource == MarchResourceType.UNKNOWN) {
			return null;
		}
		MarchQueueRegion row = MARCH_QUEUE_REGIONS[queueIndex];
		PointData rowPoint = new PointData(
				(row.topLeft().getX() + row.bottomRight().getX()) / 2,
				(row.topLeft().getY() + row.bottomRight().getY()) / 2);
		LocalDateTime returnEstimate = LocalDateTime.now().plus(
				slot.countdown() == null ? java.time.Duration.ofMinutes(5) : slot.countdown());
		return new GatherMarchCandidate(resource, queueIndex, returnEstimate, rowPoint);
	}

private record MarchQueueRegion(PointData topLeft, PointData bottomRight) {
	}

private record GatherMarchCandidate(MarchResourceType type, int queueIndex, LocalDateTime returnAt, PointData rowPoint) {
	}

private void hydrateConfiguration() {
		this.useSmartProcessing = profile.getConfig(ConfigurationKeyEnum.INTEL_SMART_PROCESSING_BOOL, Boolean.class);
		this.recallGatherTroopsFlow = profile.getConfig(ConfigurationKeyEnum.INTEL_RECALL_GATHER_TROOPS_BOOL,
				Boolean.class);
		this.useFlag = profile.getConfig(ConfigurationKeyEnum.INTEL_USE_FLAG_BOOL, Boolean.class);
		this.flagNumber = useFlag ? profile.getConfig(ConfigurationKeyEnum.INTEL_BEASTS_FLAG_INT, Integer.class) : null;
		this.beastsEnabled = profile.getConfig(ConfigurationKeyEnum.INTEL_BEASTS_BOOL, Boolean.class);
		this.fireBeastsEnabled = profile.getConfig(ConfigurationKeyEnum.INTEL_FIRE_BEAST_BOOL, Boolean.class);
		this.survivorCampsEnabled = profile.getConfig(ConfigurationKeyEnum.INTEL_CAMP_BOOL, Boolean.class);
		this.explorationsEnabled = profile.getConfig(ConfigurationKeyEnum.INTEL_EXPLORATION_BOOL, Boolean.class);
		this.textHelper = new ResilientOcrExecutor<>(provider);

		logDebug(routineLogIntelligenceLine("Configuration loaded: useSmartProcessing=" + useSmartProcessing +
				", recallGatherTroopsFlow=" + recallGatherTroopsFlow + ", useFlag=" + useFlag + ", beastsEnabled="
				+ beastsEnabled));
	}

boolean hasEnoughStaminaFlow() {
		IntelStaminaGate.Outcome outcome = IntelStaminaGate.evaluate(
				StaminaService.getServices(), profile.getId(), MIN_STAMINA_REQUIRED_FLOOR,
				LocalDateTime.now(), this);

		if (mayProcessForStamina(outcome)) {
			return true;
		}

		if (outcome.status() == IntelStaminaGate.Status.UNKNOWN) {
			logWarning(routineLogIntelligenceLine("Stamina is unreadable, so Intel will retry at: "
					+ outcome.retryAt().format(DATETIME_FORMATTER) + "."));
		} else {
			int staminaValue = outcome.stamina().orElseThrow();
			logWarning(routineLogIntelligenceLine("Not enough stamina to process intel. Current stamina: " + staminaValue +
					". Required: " + MIN_STAMINA_REQUIRED_FLOOR + "."));
		}
		return false;
	}

static boolean mayProcessForStamina(IntelStaminaGate.Outcome outcome) {
	return outcome.allowed();
}

private void manageRescheduling(boolean anyIntelProcessed, boolean nonBeastIntelProcessed,
			MarchesAvailable marchesAvailable) {
		sleepTask(500);

		intelScreenHelper.ensureOnIntelScreen();
		releaseElapsedIntelMarchesFlow();
		marchQueueLimitReached = !marchesAvailable.available() || intelMarchesRemaining <= 0
				|| marchQueueFullFlow();
		boolean nonMarchBoundMissionAvailable = hasNonMarchBoundIntelMissionAvailableFlow();
		boolean missionsStillAvailable = nonMarchBoundMissionAvailable || hasMarchBoundIntelMissionAvailableFlow();
		boolean onlyMarchBoundMissionsLeft = missionsStillAvailable && !nonMarchBoundMissionAvailable;

		if (onlyMarchBoundMissionsLeft && marchQueueLimitReached) {
			LocalDateTime waitUntil = resolveMarchReturnWaitTimeFlow(marchesAvailable);
			reschedule(waitUntil);
			logInfo(routineLogIntelligenceLine("Only march-bound intel missions remain and all Intel marches are occupied. "
					+ "Waiting for march return and rescheduling Intel at: " + waitUntil.format(DATETIME_FORMATTER)));
			processingTask = false;
			return;
		}

		if (!missionsStillAvailable) {
			logInfo(routineLogIntelligenceLine("No intel missions found after re-scan. Intel run is complete for now."));
			tryRescheduleFromCooldownFlow();
			processingTask = false;
			return;
		}

		if (!anyIntelProcessed) {
			consecutiveNoProgressCycles++;
			if (consecutiveNoProgressCycles >= 2) {
				LocalDateTime retryAt = LocalDateTime.now().plusMinutes(5);
				logWarning(routineLogIntelligenceLine(
						"Missions still exist but two complete scans made no progress. Stopping the loop and retrying at: "
								+ retryAt.format(DATETIME_FORMATTER)));
				reschedule(retryAt);
				processingTask = false;
				return;
			}
			logInfo(routineLogIntelligenceLine(
					"Missions still exist but none were processed. Performing one bounded confirmation scan."));
		} else {
			consecutiveNoProgressCycles = 0;
		}

		if (missionsStillAvailable && marchQueueLimitReached && nonMarchBoundMissionAvailable) {
			logInfo(routineLogIntelligenceLine("Intel march-bound missions are blocked, but Survivor/Journey missions remain. Continuing without march consumption."));
		}

		logInfo(routineLogIntelligenceLine("Missions are available. Continuing Intel mission processing."));
	}

	private LocalDateTime resolveMarchReturnWaitTimeFlow(MarchesAvailable marchesAvailable) {
		LocalDateTime now = LocalDateTime.now();
		LocalDateTime queueRelease = marchesAvailable == null ? null : marchesAvailable.rescheduleTo();
		if (queueRelease == null) {
			queueRelease = marchQueueFullUntil;
		}
		return IntelMarchAvailabilityPolicy.resolveNextRelease(now, queueRelease, intelBeastReturnTimes);
	}

	private boolean marchQueueFullFlow() {
		return marchQueueFullUntil != null && marchQueueFullUntil.isAfter(LocalDateTime.now());
	}

	private void deferBeastsForQueuePopupFlow(ImageSearchResultData beast, String evidence) {
		sleepTask(500);
		navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
		deferBeastsForFullMarchQueueFlow(beast, evidence);
	}

	/**
	 * Hold beasts until the first possible release and keep the run going for
	 * Survivor and Journey missions, which need no march.
	 */
	private void deferBeastsForFullMarchQueueFlow(ImageSearchResultData beast, String evidence) {
		triedMarkers.release(beast.getPoint());
		holdBeasts(LocalDateTime.now(), evidence, marchHelper::readMarchQueue);
		intelScreenHelper.returnToIntelFromWilderness();
	}

	void holdBeasts(LocalDateTime now, String evidence, Supplier<List<MarchSlotState>> queue) {
		LocalDateTime ownRelease = IntelMarchAvailabilityPolicy.ownBeastRelease(now, intelBeastReturnTimes);
		String reason;
		if (IntelMarchAvailabilityPolicy.waitsInVisit(now, ownRelease, true, inVisitMarchWaits)) {
			marchQueueFullUntil = ownRelease;
			marchQueueHeldByOwnBeast = true;
			reason = "a beast march from this visit returns then";
		} else {
			List<MarchSlotState> slots = queue.get();
			LocalDateTime queueRelease = now.plus(IntelMarchAvailabilityPolicy.fullQueueRetry(slots));
			marchQueueFullUntil = IntelMarchAvailabilityPolicy.resolveNextRelease(
					now, queueRelease, intelBeastReturnTimes);
			marchQueueHeldByOwnBeast = false;
			reason = marchQueueFullUntil.isBefore(queueRelease)
					? "a beast march from this visit returns then"
					: IntelMarchAvailabilityPolicy.describeFullQueueRetry(slots);
		}
		marchQueueLimitReached = true;
		logInfo(routineLogIntelligenceLine(evidence + ". Beasts wait until "
				+ marchQueueFullUntil.format(DATETIME_FORMATTER) + " (" + reason + ")."));
	}

	/**
	 * Keeps the visit going after an unexplained Deploy miss. Returns false once the
	 * bounded retries are spent, leaving the caller to warn and reschedule.
	 */
	boolean recoverDeployMiss(PointData beast, LocalDateTime attackedAt, LocalDateTime now, String marchHeader) {
		String evidence = "Deploy screen did not open after Attack (marchHeaderOcr='" + marchHeader + "')";
		LocalDateTime release = IntelMarchAvailabilityPolicy.deployMissRelease(
				attackedAt, now, intelBeastReturnTimes, inVisitMarchWaits);
		if (release != null) {
			triedMarkers.release(beast);
			marchQueueFullUntil = release;
			marchQueueHeldByOwnBeast = true;
			marchQueueLimitReached = true;
			logInfo(routineLogIntelligenceLine(evidence + " while a beast march from this visit was out. "
					+ "Beasts wait until " + release.format(DATETIME_FORMATTER) + "."));
			return true;
		}
		if (deployMissRetried) {
			return false;
		}
		deployMissRetried = true;
		triedMarkers.release(beast);
		logInfo(routineLogIntelligenceLine(evidence + ". Trying the beast once more from the Intel map."));
		return true;
	}

	void recordBeastReturn(LocalDateTime returnAt) {
		intelBeastReturnTimes.add(returnAt);
	}

	private void releaseElapsedIntelMarchesFlow() {
		LocalDateTime now = LocalDateTime.now();
		int returned = countElapsedIntelMarches(now, intelBeastReturnTimes);
		if (returned == 0) {
			return;
		}

		intelBeastReturnTimes.removeIf(returnAt -> returnAt == null || !returnAt.isAfter(now));
		intelMarchesRemaining = Math.min(maxIntelMarches, intelMarchesRemaining + returned);
		if (useFlag && intelMarchesRemaining > 0) {
			beastMarchSent = false;
		}
		logInfo(routineLogIntelligenceLine("Released " + returned
				+ " Intel march slot(s) from elapsed travel x2 ETA; available="
				+ intelMarchesRemaining + "/" + maxIntelMarches + "."));
	}

	static int countElapsedIntelMarches(LocalDateTime now, List<LocalDateTime> returnTimes) {
		if (now == null || returnTimes == null) {
			return 0;
		}
		return (int) returnTimes.stream()
				.filter(returnAt -> returnAt != null && !returnAt.isAfter(now))
				.count();
	}

	private void initializeIntelMarchCountersFlow(int idleMarches) {
		int resolved = resolveIntelMarchCapacity(resolveConfiguredIntelMarchesFlow(), idleMarches, useFlag);

		maxIntelMarches = resolved;
		intelMarchesRemaining = resolved;

		logInfo(routineLogIntelligenceLine("Initialized internal Intel march counter: " + intelMarchesRemaining
				+ "/" + maxIntelMarches + " (Beast/Fire Beast only, mode="
				+ (useFlag ? "single configured flag" : "parallel without flag") + ")."));
	}

	static int resolveIntelMarchCapacity(int configuredMarches, int idleMarches, boolean useFlag) {
		int available = Math.max(0, idleMarches);
		return useFlag
				? Math.min(1, available)
				: Math.min(Math.max(0, configuredMarches), available);
	}

	private int resolveConfiguredIntelMarchesFlow() {
		// Changed by pernerch | Date: 2026-07-04 | Why: keep one source of truth for configured march capacity plus runtime override.
		Integer configuredMarches = profile.getConfig(ConfigurationKeyEnum.GATHER_ACTIVE_MARCH_QUEUE_INT, Integer.class);
		int resolved = configuredMarches != null ? configuredMarches : MAX_INTEL_MARCH_SLOTS;
		resolved = Math.max(MIN_INTEL_MARCH_SLOTS, Math.min(MAX_INTEL_MARCH_SLOTS, resolved));
		if (intelMarchCapacityOverride != null) {
			resolved = Math.min(resolved, intelMarchCapacityOverride);
		}
		return resolved;
	}

	private void applyIntelMarchCapacityOverrideFlow(int adjustedCapacity, String reason) {
		// Changed by pernerch | Date: 2026-07-04 | Why: clamp and apply temporary capacity downgrade when VIP-expiry conditions are detected.
		int normalized = Math.max(MIN_INTEL_MARCH_SLOTS, Math.min(MAX_INTEL_MARCH_SLOTS, adjustedCapacity));
		if (intelMarchCapacityOverride != null && intelMarchCapacityOverride == normalized) {
			return;
		}

		intelMarchCapacityOverride = normalized;
		logWarning(routineLogIntelligenceLine("Adjusted internal Intel march capacity to " + normalized
				+ " (possibly VIP expired). Reason: " + reason));

		if (maxIntelMarches > 0) {
			maxIntelMarches = normalized;
			intelMarchesRemaining = Math.min(intelMarchesRemaining, normalized);
			logInfo(routineLogIntelligenceLine("Internal Intel march counter updated after capacity adjustment: "
					+ intelMarchesRemaining + "/" + maxIntelMarches + "."));
		}
	}

	private boolean hasNonMarchBoundIntelMissionAvailableFlow() {
		if (survivorCampsEnabled) {
			for (TemplatesEnum template : survivorTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}

		if (explorationsEnabled) {
			for (TemplatesEnum template : journeyTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}

		return false;
	}

	private boolean hasMarchBoundIntelMissionAvailableFlow() {
		if (fireBeastsEnabled && locateIntelPatternMono(
				TemplatesEnum.INTEL_FIRE_BEAST, SearchConfigConstants.DEFAULT_SINGLE)
				.isFound()) {
			return true;
		}

		if (beastsEnabled) {
			for (TemplatesEnum template : beastTemplates()) {
				if (locateIntelPatternMono(template, SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
					return true;
				}
			}
		}
		return false;
	}

	private ImageSearchResultData locateIntelPatternMono(TemplatesEnum template, SearchConfig config) {
		ImageSearchResultData result = templateSearchHelper.locatePatternMono(template, config);
		if (result.isFound() && intelPatternPreference.recordMatch(template)) {
			logInfo(routineLogIntelligenceLine("Fire Crystal Intel marker confirmed by " + template
					+ ". Prioritizing Fire Crystal marker variants for the rest of this run."));
		}
		return result;
	}

	private List<ImageSearchResultData> locateIntelPatternsMono(TemplatesEnum template, SearchConfig config) {
		List<ImageSearchResultData> hits = templateSearchHelper.locateAllPatternsMono(template, config);
		if (hits == null || hits.isEmpty()) {
			return List.of();
		}
		if (intelPatternPreference.recordMatch(template)) {
			logInfo(routineLogIntelligenceLine("Fire Crystal Intel marker confirmed by " + template
					+ ". Prioritizing Fire Crystal marker variants for the rest of this run."));
		}
		return hits;
	}

	private ImageSearchResultData locateIntelViewButton() {
		long deadline = System.nanoTime() + INTEL_VIEW_POLL_TIMEOUT_MILLIS * 1_000_000L;
		ImageSearchResultData view = ImageSearchResultData.miss();
		boolean dismissedRewards = false;
		while (System.nanoTime() < deadline) {
			view = templateSearchHelper.locatePattern(
					TemplatesEnum.INTEL_VIEW, SearchConfigConstants.DEFAULT_SINGLE);
			if (view.isFound()) {
				return view;
			}
			if (!dismissedRewards && dismissIntelRewardsOverlay()) {
				dismissedRewards = true;
				continue;
			}
			sleepTask(INTEL_VIEW_POLL_MILLIS);
		}
		return view;
	}

	/**
	 * After Attack, Deploy may load slowly. Overnight misses used a single
	 * 500ms settle; poll the Intel Deploy template for a few seconds.
	 */
	private ImageSearchResultData locateIntelDeployButton() {
		long deadline = System.nanoTime() + 4_000L * 1_000_000L;
		ImageSearchResultData deploy = ImageSearchResultData.miss();
		while (System.nanoTime() < deadline) {
			deploy = templateSearchHelper.locatePattern(
					TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.DEFAULT_SINGLE);
			if (deploy.isFound()) {
				return deploy;
			}
			sleepTask(400);
		}
		return deploy;
	}

	/**
	 * Completed Intel missions can show a Rewards overlay ("Tap anywhere to exit")
	 * that covers View. Dismiss once per poll cycle when that hint is present.
	 */
	private boolean dismissIntelRewardsOverlay() {
		try {
			String ocrText = emuManager.readText(
					EMULATOR_NUMBER,
					CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.topLeft(),
					CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.bottomRight(),
					CommonOCRSettings.STARTUP_EXIT_HINT_SETTINGS,
					true);
			if (!TrekExitHintClassifier.inspect(ocrText).detected()) {
				return false;
			}
			logInfo(routineLogIntelligenceLine(
					"Dismissing Intel Rewards overlay before looking for View."));
			tapInside(CommonGameAreas.STARTUP_EXIT_HINT_TAP_AREA);
			sleepTask(700);
			return true;
		} catch (Exception exception) {
			return false;
		}
	}

	private void missIntelView(String missionKind) {
		String snapshot = "";
		if (!viewMissSnapshotTaken) {
			viewMissSnapshotTaken = true;
			snapshot = "; " + TaskDiagnosticSnapshots.capture(
					emuManager, EMULATOR_NUMBER, "intel", "view-missing-" + missionKind,
					emuManager.peekLastFrame(EMULATOR_NUMBER), profile);
		}
		logWarning(routineLogIntelligenceLine(
				"Could not find the 'View' button for the " + missionKind
						+ ". Skipping this marker for the rest of the visit" + snapshot + "."));
		pressBack();
	}

	private boolean handleBeastIntel() {
		intelScreenHelper.ensureOnIntelScreen();
		boolean beastFound = false;


		if (fireBeastsEnabled && !(useFlag && beastMarchSent)) {
			logDebug(routineLogIntelligenceLine("Scanning for fire beasts."));
			if (seekAndProcessGrayscale(TemplatesEnum.INTEL_FIRE_BEAST, this::handleBeast)) {
				beastFound = true;
				if (useFlag || !processingTask || marchQueueLimitReached) {
					return true;

				}
			}
		}


		if (!(useFlag && beastMarchSent)) {
			logDebug(routineLogIntelligenceLine("Scanning for beasts using grayscale matching."));
			for (TemplatesEnum beast_screening : beastTemplates()) {
				if (seekAndProcessGrayscale(beast_screening, this::handleBeast)) {
					beastFound = true;
					break;
				}
			}
		}

		return beastFound;
	}

private void handleSurvivor(ImageSearchResultData result) {
		tapInside(result);
		sleepTask(INTEL_MARKER_TAP_SETTLE_MILLIS);

		ImageSearchResultData view = locateIntelViewButton();
		if (!view.isFound()) {
			missIntelView("survivor");
			return;
		}

		tapInside(view);
		sleepTask(500);

		ImageSearchResultData rescue = templateSearchHelper.locatePattern(TemplatesEnum.INTEL_RESCUE, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (!rescue.isFound()) {
			logWarning(routineLogIntelligenceLine("Could not find the 'Rescue' button for the survivor. Going back."));
			pressBack();
			pressBack();

			return;
		}

		tapInside(rescue);
		sleepTask(800);
		intelScreenHelper.returnToIntelFromWilderness();
		survivorMissionsSincePause++;
		StaminaService.getServices().subtractStamina(profile.getId(), SURVIVOR_STAMINA_COST_VALUE);
		StatisticsService.obtain().addToCounter(profile, "Intel Survivor Camps", 1);
	}

private void handleJourney(ImageSearchResultData result) {
		tapInside(result);
		sleepTask(INTEL_MARKER_TAP_SETTLE_MILLIS);

		ImageSearchResultData view = locateIntelViewButton();
		if (!view.isFound()) {
			missIntelView("journey");
			return;
		}

		tapInside(view);
		sleepTask(500);

		ImageSearchResultData explore = templateSearchHelper.locatePattern(TemplatesEnum.INTEL_EXPLORE, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (!explore.isFound()) {
			logWarning(routineLogIntelligenceLine("Could not find the 'Explore' button for the journey. Going back."));
			pressBack();
			pressBack();

			return;
		}

		tapInside(explore);
		sleepTask(500);
		tapNear(new PointData(520, 1200));
		long deadline = System.nanoTime() + JOURNEY_RESULT_TIMEOUT_MILLIS * 1_000_000L;
		sleepTask(JOURNEY_INITIAL_RESULT_WAIT_MILLIS);

		ImageSearchResultData victory = ImageSearchResultData.miss();
		ImageSearchResultData defeat = ImageSearchResultData.miss();
		boolean extended = false;
		while (true) {
			victory = templateSearchHelper.locatePattern(
					TemplatesEnum.EXPLORATION_VICTORY, SearchConfigConstants.DEFAULT_SINGLE);
			if (victory.isFound()) {
				break;
			}
			defeat = templateSearchHelper.locatePattern(
					TemplatesEnum.EXPLORATION_DEFEAT, SearchConfigConstants.DEFAULT_SINGLE);
			if (defeat.isFound()) {
				break;
			}
			if (System.nanoTime() >= deadline) {
				if (extended || !isJourneyBattleRunning()) {
					break;
				}
				extended = true;
				deadline = System.nanoTime() + IntelJourneyBattle.EXTRA_WAIT_MILLIS * 1_000_000L;
				logInfo(routineLogIntelligenceLine("Journey battle is still running. Waiting up to 45 more seconds."));
			}
			sleepTask(JOURNEY_RESULT_POLL_MILLIS);
		}
		if (defeat.isFound()) {
			logInfo(routineLogIntelligenceLine(
					"Journey Defeat confirmed. Leaving the result screen without a 5-minute victory retry."));
			// "Tap anywhere to exit" — avoid Retry / Gain Power arrows.
			tapNear(new PointData(360, 1100), 12);
			sleepTask(800);
			intelScreenHelper.returnToIntelFromWilderness();
			StaminaService.getServices().subtractStamina(profile.getId(), JOURNEY_STAMINA_COST_VALUE);
			return;
		}
		if (!victory.isFound()) {
			logWarning(routineLogIntelligenceLine(
					"Journey victory was not confirmed within 45 seconds. Retrying Intel in 5 minutes."));
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;
			return;
		}

		logInfo(routineLogIntelligenceLine("Journey victory confirmed. Leaving the result screen."));
		tapInside(JOURNEY_VICTORY_CONTINUE_AREA);
		sleepTask(800);
		intelScreenHelper.returnToIntelFromWilderness();
		StaminaService.getServices().subtractStamina(profile.getId(), JOURNEY_STAMINA_COST_VALUE);
		StatisticsService.obtain().addToCounter(profile, "Intel Journeys", 1);
	}

private boolean isJourneyBattleRunning() {
		return stringHelper.attemptRecognition(IntelJourneyBattle.AUTO_AREA, 1, 0L, IntelJourneyBattle.AUTO_TEXT,
				IntelJourneyBattle::isRunning, text -> text) != null;
	}

void handleBeast(ImageSearchResultData beast) {
		deployingBeast = true;
		try {
			deployBeast(beast);
		} finally {
			deployingBeast = false;
		}
	}

void deployBeast(ImageSearchResultData beast) {
		if (marchQueueLimitReached) {
			logInfo(routineLogIntelligenceLine("Beast detected but march queue is full. Skipping deployment but marking as detected."));
			return;
		}

		if (useFlag && beastMarchSent) {
			logInfo(routineLogIntelligenceLine("Beast march already sent with flag. Skipping beast hunt."));
			return;
		}

		tapInside(beast);
		sleepTask(INTEL_MARKER_TAP_SETTLE_MILLIS);

		ImageSearchResultData view = locateIntelViewButton();
		if (!view.isFound()) {
			missIntelView("beast");
			return;
		}
		tapInside(view);
		sleepTask(500);

		ImageSearchResultData attack = templateSearchHelper.locatePattern(TemplatesEnum.INTEL_ATTACK, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (!attack.isFound()) {
			ImageSearchResultData stillOpen = templateSearchHelper.locatePattern(
					TemplatesEnum.INTEL_VIEW, SearchConfigConstants.DEFAULT_SINGLE);
			if (stillOpen.isFound()) {
				logDebug(routineLogIntelligenceLine("Beast popup is still open after View. Tapping View once more."));
				tapInside(stillOpen);
				sleepTask(1_000);
				attack = templateSearchHelper.locatePattern(TemplatesEnum.INTEL_ATTACK, SearchConfigConstants.SINGLE_WITH_RETRIES);
			}
		}
		if (!attack.isFound()) {
			logWarning(routineLogIntelligenceLine("Could not find the 'Attack' button for the beast. Going back."));
			pressBack();
			pressBack();

			return;
		}
		LocalDateTime attackedAt = LocalDateTime.now();
		tapInside(attack);
		// Deploy UI often arrives after Attack settle; 500ms was too short overnight.
		sleepTask(1_500);
		if (deploymentHelper.isMarchQueueFull()) {
			deferBeastsForQueuePopupFlow(beast, "March Queue popup confirmed that no slot is available");
			return;
		}

		ImageSearchResultData deployButton = locateIntelDeployButton();
		if (!deployButton.isFound()) {
			ImageSearchResultData stillOpen = templateSearchHelper.locatePattern(
					TemplatesEnum.INTEL_ATTACK, SearchConfigConstants.DEFAULT_SINGLE);
			if (stillOpen.isFound()) {
				logInfo(routineLogIntelligenceLine("Attack was still showing after the tap. Tapping it once more."));
				tapInside(stillOpen);
				sleepTask(1_500);
				deployButton = locateIntelDeployButton();
			}
		}
		if (!deployButton.isFound()) {
			// Overnight frames often stayed on Wilderness with 6/6 marches and no Deploy UI.
			// The full-queue popup can appear a beat after Attack; check again before giving up.
			if (deploymentHelper.isMarchQueueFull()) {
				deferBeastsForQueuePopupFlow(beast, "March Queue popup confirmed after Deploy miss");
				return;
			}
			String marchHeader = readMarchPanelHeaderOcr();
			if (isSaturatedMarchHeader(marchHeader)) {
				deferBeastsForFullMarchQueueFlow(beast,
						"Wilderness march panel shows a full queue ('" + marchHeader + "') after Attack");
				return;
			}
			FormationConfirmationDialog.Evidence formation =
					FormationConfirmationDialog.inspect(emuManager.captureScreen(EMULATOR_NUMBER));
			if (formation.detected()) {
				logWarning(routineLogIntelligenceLine(
						"Formation Confirmation after Attack instead of Deploy; tapping Exit. No march was sent."));
				tapInside(formation.exit());
				sleepTask(700);
			} else if (recoverDeployMiss(beast.getPoint(), attackedAt, LocalDateTime.now(), marchHeader)) {
				navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
				intelScreenHelper.returnToIntelFromWilderness();
				return;
			}
			String snapshot = TaskDiagnosticSnapshots.capture(
					emuManager, EMULATOR_NUMBER, "intel", "deploy-missing-after-attack",
					emuManager.peekLastFrame(EMULATOR_NUMBER), profile);
			logWarning(routineLogIntelligenceLine(
					"Deploy screen was not confirmed after Attack. No march was sent; retrying in 5 minutes"
							+ "; marchHeaderOcr='" + marchHeader + "'"
							+ (snapshot.isBlank() ? "" : "; " + snapshot)));
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;
			return;
		}


		if (useFlag) {
			logInfo(routineLogIntelligenceLine("Formation setup: selecting flag #" + flagNumber + "."));
			if (!marchHelper.selectFlag(flagNumber)) {
				logWarning(routineLogIntelligenceLine("Configured formation #" + flagNumber
						+ " is unavailable. Cancelling beast deployment."));
				pressBack();
				reschedule(LocalDateTime.now().plusMinutes(5));
				processingTask = false;
				return;
			}
			logInfo(routineLogIntelligenceLine("Formation setup: flag #" + flagNumber + " confirmed."));
		} else if (deploymentHelper.tapEqualize()) {
			logInfo(routineLogIntelligenceLine("Formation setup: no flag configured; using Equalize."));
			sleepTask(300);
		}

		var deployment = deploymentHelper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);
		long travelTimeSeconds = deployment.travelTimeSeconds();
		int spentStamina = deployment.staminaCost();
		if (deploymentHelper.hasNoDeployableTroops()) {
			logWarning(routineLogIntelligenceLine(
					"Deployment has no available troops. No march was sent; retrying in 5 minutes."));
			pressBack();
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;
			return;
		}
		if (deploymentHelper.isDeployCostRed()) {
			logWarning(routineLogIntelligenceLine(
					"Deployment stamina cost is red. No march was sent or deducted; retrying in 5 minutes."));
			pressBack();
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;
			return;
		}

		IntelDeploymentPreflight.Decision preflight = IntelDeploymentPreflight.assess(travelTimeSeconds);
		if (!preflight.allowed()) {
			logWarning(routineLogIntelligenceLine("Deployment refused before tapping Deploy: "
					+ preflight.evidence() + ". Retrying in 5 minutes."));
			pressBack();
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;
			return;
		}


		ImageSearchResultData deploy = templateSearchHelper.locatePattern(TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (!deploy.isFound()) {
			logError(routineLogIntelligenceLine("Deploy button not detected. Planning next run to try again in 5 minutes."));
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;

			return;
		}

		logInfo(routineLogIntelligenceLine("Tapping Deploy for Intel beast: travelSeconds="
				+ travelTimeSeconds + ", staminaCost=" + spentStamina + "."));
		tapInside(deploy);
		sleepTask(1000);
		if (deploymentHelper.isMarchQueueFull()) {
			deferBeastsForQueuePopupFlow(beast, "March Queue became full before Deploy completed");
			return;
		}


		ImageSearchResultData confirmDialog = templateSearchHelper.locatePattern(TemplatesEnum.DEPLOY_CONFIRMATION_DIALOG, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (confirmDialog.isFound()) {
			logInfo(routineLogIntelligenceLine("Deployment confirmation dialog detected (troop imbalance). Confirming deployment."));
			tapNear(new PointData(211, 713));
			sleepTask(300);
			tapNear(new PointData(509, 789));
			sleepTask(300);
		}

		if (deploymentHelper.isSameTargetDialog()) {
			logInfo(routineLogIntelligenceLine(
					"Another march is already targeting this beast. Cancelling deployment without stamina deduction."));
			pressBack();
			pressBack();
			reschedule(LocalDateTime.now().plusMinutes(1));
			processingTask = false;
			return;
		}

		deploy = templateSearchHelper.locatePattern(TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (deploy.isFound()) {
			logWarning(routineLogIntelligenceLine("Deploy button still present after deployment attempt. March may not have completed. Planning next run in 5 minutes."));
			reschedule(LocalDateTime.now().plusMinutes(5));
			processingTask = false;

			return;
		}

		logInfo(routineLogIntelligenceLine("Beast march deployed finished cleanly."));
		beastMarchSent = true;
		intelMarchesRemaining = Math.max(0, intelMarchesRemaining - 1);
		if (intelMarchesRemaining <= 0) {
			marchQueueLimitReached = true;
		}
		logInfo(routineLogIntelligenceLine("Internal Intel march counter updated: " + intelMarchesRemaining
				+ "/" + maxIntelMarches + " remaining after Beast/Fire Beast deployment."));
		StatisticsService.obtain().addToCounter(profile, "Intel Beast", 1);


		staminaHelper.subtractStamina(spentStamina, false);


		if (useSmartProcessing) {
			LocalDateTime rescheduleTime = LocalDateTime.now().plusSeconds(travelTimeSeconds * 2);
			recordBeastReturn(rescheduleTime);
			if (useFlag) {
				logInfo(routineLogIntelligenceLine("Intel beast march return ETA: "
						+ GameTimeUtils.formatCountdown(rescheduleTime)
						+ ". Flag mode permits no additional parallel Beast/Fire Beast march; "
						+ "continuing only for non-march Intel missions."));
			} else {
				logInfo(routineLogIntelligenceLine("Smart Intel beast march return ETA: "
						+ GameTimeUtils.formatCountdown(rescheduleTime)
						+ ". Continuing loop to use remaining available marches."));
			}
		}
		intelScreenHelper.returnToIntelFromWilderness();
	}

	private void waitForSurvivorBatchCooldownFlow() {
		if (!survivorBatchCooldownRequired(survivorMissionsSincePause)) {
			return;
		}
		logInfo(routineLogIntelligenceLine("Survivor batch limit reached (" + SURVIVOR_BATCH_LIMIT
				+ "). Waiting 20 seconds before taking a fresh Intel marker snapshot."));
		sleepTask(SURVIVOR_BATCH_PAUSE_MILLIS);
		survivorMissionsSincePause = 0;
	}

	static boolean survivorBatchCooldownRequired(int launchedSincePause) {
		return launchedSincePause >= SURVIVOR_BATCH_LIMIT;
	}

	/**
	 * Reads the World march panel's "Marching N/N" row. The current panel sits in
	 * {@link CommonGameAreas#MARCH_PANEL_COUNT_ROW}; older layouts put it in
	 * {@link CommonGameAreas#MARCH_PANEL_HEADER_AREA}. Returns "" when neither band
	 * holds a Marching count.
	 */
	private String readMarchPanelHeaderOcr() {
		try {
			emuManager.captureScreen(EMULATOR_NUMBER);
			for (AreaData band : new AreaData[] {
					CommonGameAreas.MARCH_PANEL_COUNT_ROW, CommonGameAreas.MARCH_PANEL_HEADER_AREA }) {
				String text = emuManager.readText(EMULATOR_NUMBER, band.topLeft(), band.bottomRight(),
						CommonOCRSettings.MARCH_PANEL_HEADER_SETTINGS, true);
				if (isMarchingHeader(text)) {
					return text.trim();
				}
			}
		} catch (Exception ignored) {
			// An unreadable header leaves the Deploy miss unexplained; the caller logs it.
		}
		return "";
	}

	private static final java.util.regex.Pattern MARCHING_HEADER =
			java.util.regex.Pattern.compile("(?i)arch\\w*\\s*(\\d{1,2})\\s*/\\s*(\\d{1,2})");

	/** True for a "Marching N/N" read; a bare fraction elsewhere on the map is not the header. */
	static boolean isMarchingHeader(String text) {
		return text != null && MARCHING_HEADER.matcher(text).find();
	}

	/**
	 * Wilderness frames after Attack often show "Marching 6/6" with no Deploy UI and no
	 * march-full popup. Treat equal positive slot counts as saturated.
	 */
	static boolean isSaturatedMarchHeader(String headerText) {
		if (headerText == null || headerText.isBlank()) {
			return false;
		}
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("(\\d+)\\s*/\\s*(\\d+)")
				.matcher(headerText);
		if (!matcher.find()) {
			return false;
		}
		try {
			int used = Integer.parseInt(matcher.group(1));
			int total = Integer.parseInt(matcher.group(2));
			return used > 0 && total > 0 && used >= total;
		} catch (NumberFormatException ignored) {
			return false;
		}
	}
}
