package dev.frostguard.tasks.combat;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.data.entity.DailyTask;
import dev.frostguard.data.repository.DailyTaskRepository;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.helper.DeploymentHelper;
import dev.frostguard.api.domain.MarchSlotState;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.HorizontalStripSeeker;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.nav.WorldSearchStrip;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.engine.service.TaskManagementService;

public class BeastSlayRoutine extends DelayedTask {

	private static final int DEFAULT_STAMINA_RESERVE = 130;
	private static final SearchConfig BEAST_TAB_SEARCH = SearchConfig.builder()
			.withArea(WorldSearchStrip.AREA).withMaxAttempts(2).withDelay(200L).build();
	// The beast popup opens above or below the target, so Attack can sit anywhere in this column.
	static final AreaData ATTACK_AREA = AreaData.of(200, 300, 520, 1250);
	private static final SearchConfig ATTACK_SEARCH = SearchConfig.builder()
			.withArea(ATTACK_AREA).withMaxAttempts(2).withDelay(300L).build();

	private final DailyTaskRepository iDailyTaskRepository = DailyTaskRepository.getRepository();
	private final TaskManagementService taskManagementService = TaskManagementService.shared();

	private int maxQueues;
	private int beastLevel;
	private int staminaReserve;

	/** Tracks the earliest time this task should resume (like GatherRoutine pattern). */
	private LocalDateTime earliestReschedule;

	public BeastSlayRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
		super(profile, tpTask);
	}

	@Override
	protected boolean consumesStamina() {
		return true;
	}

	@Override
	protected void execute() {
		earliestReschedule = null;

		// Load configuration
		Integer configMarches = profile.getConfig(ConfigurationKeyEnum.BEAST_HUNTING_MARCHES_INT, Integer.class);
		this.maxQueues = (configMarches != null) ? configMarches : 3;
		Integer configLevel = profile.getConfig(ConfigurationKeyEnum.BEAST_HUNTING_LEVEL_INT, Integer.class);
		this.beastLevel = (configLevel != null) ? configLevel : 30;
		Integer configReserve = profile.getConfig(ConfigurationKeyEnum.STAMINA_RESERVE_INT, Integer.class);
		this.staminaReserve = (configReserve != null) ? configReserve : DEFAULT_STAMINA_RESERVE;

		// Yield to Intel if it is about to run, so Beast Hunting never starves it.
		if (shouldDeferToIntel()) {
			logInfo("Intel task is scheduled to run soon. Planning next Beast run 5 min later.");
			reschedule(LocalDateTime.now().plusMinutes(5));
			return;
		}

		// Only spend stamina above the reserve, so at least `staminaReserve` stays for Intel/Rally.
		int minToAct = staminaReserve + 1;

		// Use staminaHelper to check stamina (already read during initialization/validation)
		if (!staminaHelper.checkStaminaAndMarchesOrReschedule(
				minToAct, staminaReserve + DeploymentHelper.MAX_ATTACK_STAMINA_COST, this)) {
			return;
		}

		int currentStamina = staminaHelper.getCurrentStamina();
		logInfo("Initiating beast attacks. Stamina: " + currentStamina + ", Reserve: " + staminaReserve
				+ ", Max queues: " + maxQueues + ", Beast level: " + beastLevel);

		int attacksDone = 0;

		// Fill available queues with beast attacks, never dipping below the reserve
		while (currentStamina > staminaReserve && attacksDone < maxQueues) {
			List<MarchSlotState> marchQueue = marchHelper.readMarchQueue();
			if (!marchQueue.isEmpty() && marchQueue.stream().noneMatch(MarchSlotState::isIdle)) {
				logInfo("No idle march queue available for Beast Hunting after " + attacksDone
						+ " attacks. Retrying in 5 min.");
				updateReschedule(LocalDateTime.now().plusMinutes(5));
				break;
			}

			sleepTask(6000);
			// Open the creature search menu
			String tabFailure = navigationHelper.openWorldSearchPanel() ? selectBeastTab() : "search-panel-closed";
			if (tabFailure != null) {
				String snapshot = TaskDiagnosticSnapshots.capture(
						emuManager, EMULATOR_NUMBER, "beasthunting", tabFailure, profile);
				logWarning("Could not select the Beasts tab (" + tabFailure + "). "
						+ "Skipping attack to avoid hitting the wrong creature. Retrying in 5 min. " + snapshot);
				navigationHelper.ensureCorrectScreenLocation(LaunchPoint.WORLD);
				updateReschedule(LocalDateTime.now().plusMinutes(5));
				break;
			}

			// go to level 1
			swipe(new PointData(180, 1050), new PointData(1, 1050));

			// select beast level
			tapInside(new PointData(470, 1040), new PointData(500, 1070), beastLevel - 1, 100);
			sleepTask(1000);
			// click search
			tapInside(new PointData(301, 1200), new PointData(412, 1229));
			sleepTask(6000);

			openAttackFormation();


			try {
				if (deploymentHelper.hasNoDeployableTroops()) {
					logWarning("No deployable troops are available for Beast Hunting.");
					pressBack();
					updateReschedule(LocalDateTime.now().plusMinutes(5));
					break;
				}
				if (!templateSearchHelper.locatePattern(
						TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES).isFound()) {
					logWarning("Deploy button not found; the formation screen did not open after Attack.");
					updateReschedule(LocalDateTime.now().plusMinutes(5));
					break;
				}
				var deployment = deploymentHelper.readScreen(DeploymentHelper.MAX_ATTACK_STAMINA_COST);
				long travelSeconds = deployment.travelTimeSeconds();
				int staminaCost = deployment.staminaCost();
				if (deploymentHelper.isDeployCostRed()) {
					logWarning("Deploy stamina cost is red; no attack was sent or deducted.");
					pressBack();
					updateReschedule(LocalDateTime.now().plusMinutes(5));
					break;
				}
				if (currentStamina - staminaCost < staminaReserve) {
					int target = staminaReserve + DeploymentHelper.MAX_ATTACK_STAMINA_COST;
					LocalDateTime retryAt = LocalDateTime.now().plusMinutes(
							staminaHelper.staminaRegenerationTime(currentStamina, target));
					logInfo("Deployment costs " + staminaCost + " stamina; current " + currentStamina
							+ " would cross reserve " + staminaReserve + ". Waiting until " + target + ".");
					pressBack();
					deferForStamina(staminaReserve + staminaCost, target, retryAt);
					updateReschedule(retryAt);
					break;
				}

				ImageSearchResultData deploy = templateSearchHelper.locatePattern(
						TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES);
				if (!deploy.isFound()) {
					logWarning("Deploy button not found after reading the formation screen.");
					updateReschedule(LocalDateTime.now().plusMinutes(5));
					break;
				}
				tapInside(deploy);
				sleepTask(1000);

				if (deploymentHelper.isSameTargetDialog()) {
					logWarning("Another march is already targeting this beast; cancelling deployment.");
					pressBack();
					pressBack();
					updateReschedule(LocalDateTime.now().plusMinutes(1));
					break;
				}

				ImageSearchResultData deployStillPresent = templateSearchHelper.locatePattern(
						TemplatesEnum.DEPLOY_BUTTON, SearchConfigConstants.SINGLE_WITH_2_RETRIES);
				if (deployStillPresent.isFound()) {
					logWarning("Deploy button remained visible; stamina and statistics were not updated.");
					updateReschedule(LocalDateTime.now().plusMinutes(5));
					break;
				}

				staminaHelper.subtractStamina(staminaCost, false);
				currentStamina = staminaHelper.getCurrentStamina();
				attacksDone++;
				StatisticsService.obtain().addToCounter(profile, "Beast Attacks Sent", 1);

				// March returns in ~2x travel time
				long returnSeconds = (travelSeconds > 0) ? travelSeconds * 2 : 120;
				LocalDateTime marchReturn = LocalDateTime.now().plusSeconds(returnSeconds);
				updateReschedule(marchReturn);

				logInfo("Beast attacked. March returns in ~" + returnSeconds
						+ "s. Cost: " + staminaCost + ", remaining stamina: " + currentStamina
						+ ", attacks done: " + attacksDone);

			} catch (Exception e) {
				TaskControlSignals.rethrowControlSignal(e);
				logError("Failed during beast attack: " + e.getMessage());
				// Conservative fallback reschedule
				updateReschedule(LocalDateTime.now().plusMinutes(5));
				break;
			}
		}

		// Finalize: reschedule to earliest beast return time (freeing the thread for other tasks)
		finalizeReschedule();
	}

	@Override
	protected LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.WORLD;
	}

	/**
	 * Finds the Beasts tab on the search strip and confirms the selection
	 * brackets surround it. Returns null once selected, otherwise the failure.
	 */
	private String selectBeastTab() {
		ImageSearchResultData beastTab = HorizontalStripSeeker.seek(
				new HorizontalStripSeeker.Host() {
					@Override
					public RawImageData captureStrip() {
						return emuManager.captureScreen(EMULATOR_NUMBER);
					}

					@Override
					public void swipe(PointData from, PointData to, int durationMs) {
						BeastSlayRoutine.this.swipe(from, to, durationMs);
					}

					@Override
					public void settle(long settleMs) {
						sleepTask(settleMs);
					}

					@Override
					public void debug(String message) {
						logDebug(message);
					}
				},
				WorldSearchStrip.SEEK,
				"Beasts search tab",
				() -> templateSearchHelper.locatePattern(TemplatesEnum.BEAST_SEARCH_ICON, BEAST_TAB_SEARCH));
		if (!beastTab.isFound()) {
			return "beast-tab-missing";
		}

		boolean selected = WorldSearchStrip.select(new WorldSearchStrip.SelectionHost() {
			@Override
			public void tap(ImageSearchResultData tab) {
				tapInside(tab);
			}

			@Override
			public void settle(long millis) {
				sleepTask(millis);
			}

			@Override
			public RawImageData capture() {
				return emuManager.captureScreen(EMULATOR_NUMBER);
			}

			@Override
			public ImageSearchResultData locate(RawImageData frame) {
				return emuManager.locatePattern(EMULATOR_NUMBER, frame, TemplatesEnum.BEAST_SEARCH_ICON,
						WorldSearchStrip.AREA.topLeft(), WorldSearchStrip.AREA.bottomRight(), 90);
			}

			@Override
			public void info(String message) {
				logInfo(message);
			}
		}, beastTab, "Beasts");
		return selected ? null : "beast-tab-unselected";
	}

	private void openAttackFormation() {
		ImageSearchResultData attack = templateSearchHelper.locatePattern(
				TemplatesEnum.GAME_HOME_SHORTCUTS_ATTACK, ATTACK_SEARCH);
		if (attack.isFound()) {
			tapInside(attack);
		} else {
			logInfo("Attack button not recognized after the beast search; tapping its usual position.");
			tapInside(new PointData(270, 600), new PointData(460, 630));
		}
		sleepTask(3000);

		ImageSearchResultData remaining = templateSearchHelper.locatePattern(
				TemplatesEnum.GAME_HOME_SHORTCUTS_ATTACK, ATTACK_SEARCH);
		if (remaining.isFound()) {
			logInfo("Attack button is still visible at " + remaining.getPoint() + "; tapping it once more.");
			tapInside(remaining);
			sleepTask(3000);
		}
	}

	/**
	 * Mirrors PolarTerrorHuntingRoutine: if Intel is enabled and scheduled to run
	 * within the next 5 minutes, Beast Hunting defers so it doesn't consume stamina
	 * Intel is about to need.
	 */
	private boolean shouldDeferToIntel() {
		if (!Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.INTEL_BOOL, Boolean.class))) {
			return false;
		}
		if (!taskManagementService.lookupTaskState(profile.getId(), TpDailyTaskEnum.INTEL.getId()).isScheduled()) {
			return false;
		}
		DailyTask intel = iDailyTaskRepository.findByAccountIdAndTaskType(profile.getId(), TpDailyTaskEnum.INTEL);
		return intel != null
				&& ChronoUnit.MINUTES.between(LocalDateTime.now(), intel.getScheduledAt()) < 5;
	}

	// ========================================================================
	// SCHEDULING HELPERS (GatherRoutine pattern)
	// ========================================================================

	private void updateReschedule(LocalDateTime t) {
		if (earliestReschedule == null || t.isBefore(earliestReschedule)) {
			earliestReschedule = t;
		}
	}

	private void finalizeReschedule() {
		if (earliestReschedule != null) {
			logInfo("Beast Hunting finished. Rescheduling to " + earliestReschedule + " (earliest march return).");
			reschedule(earliestReschedule);
		} else {
			logInfo("Beast Hunting finished. No marches dispatched. Rescheduling in 5 minutes.");
			reschedule(LocalDateTime.now().plusMinutes(5));
		}
	}

}
