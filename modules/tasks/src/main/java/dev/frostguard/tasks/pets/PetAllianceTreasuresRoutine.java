package dev.frostguard.tasks.pets;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;

import java.time.LocalDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Task that claims alliance treasures from Pet Adventure.
 * 
 * <p>
 * <b>Execution Flow:</b>
 * <ol>
 * <li>Navigate to Pets menu</li>
 * <li>Open Beast Cage</li>
 * <li>Open Alliance Treasure Map screen</li>
 * <li>Open Ally Treasure screen</li>
 * <li>Claim available treasures</li>
 * </ol>
 * 
 * <p>
 * <b>Scheduling:</b>
 * <ul>
 * <li>Success: Reschedules to next game reset</li>
 * <li>No treasure available: Reschedules to next game reset</li>
 * <li>Navigation failure: Retries in 5 minutes</li>
 * </ul>
 */
public class PetAllianceTreasuresRoutine extends DelayedTask {

	// ========================================================================
	// NAVIGATION CONSTANTS
	// ========================================================================

	/**
	 * Delay in minutes before retrying after navigation failure.
	 */
	private static final int RETRY_DELAY_MINUTES = 5;

	// ========================================================================
	// CONSTRUCTOR
	// ========================================================================

	/**
	 * Constructs a new PetAllianceTreasuresRoutine.
	 * 
	 * @param profile     The profile this task will execute for
	 * @param tpDailyTask The task type enum
	 */
	public PetAllianceTreasuresRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
		super(profile, tpDailyTask);
	}

	// ========================================================================
	// TASK CONFIGURATION
	// ========================================================================

	/**
	 * This task can start from any screen location.
	 * 
	 * @return ANY - works from both home and world screens
	 */
	@Override
	public LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.ANY;
	}

	// ========================================================================
	// MAIN EXECUTION
	// ========================================================================

	/**
	 * Executes the alliance treasure claiming process.
	 * 
	 * <p>
	 * Navigates through Pets â†’ Beast Cage â†’ Alliance Treasures and attempts
	 * to claim available rewards. Reschedules appropriately based on outcome.
	 */
	@Override
	protected void execute() {

		if (!navigateToPetAdventure()) {
			rescheduleForRetry("Pet Adventure did not open", "navigation-failed");
			return;
		}

		startPersonalAdventures();

		if (!openAllyTreasureScreen()) {
			rescheduleForRetry("Ally Treasure control not found on the Pet Adventure map; alliance claim deferred",
					"ally-treasure-missing");
			return;
		}
		claimTreasureIfAvailable();
	}

	// ========================================================================
	// NAVIGATION METHODS
	// ========================================================================

	/**
	 * Navigates from current screen to the Beast Cage menu.
	 * 
	 * <p>
	 * <b>Steps:</b>
	 * <ol>
	 * <li>Search for Pets button (with retries for reliability)</li>
	 * <li>Tap to open Pets menu</li>
	 * <li>Search for Beast Cage button</li>
	 * <li>Tap to open Beast Cage</li>
	 * </ol>
	 * 
	 * @return true if navigation succeeded, false if any step failed
	 */
	private boolean navigateToPetAdventure() {
		logDebug("Opening Pet Adventure through the Daily sidebar");
		return navigationHelper.navigateToSidebarDestination(SidebarDestination.PET_ADVENTURE);
	}

	/**
	 * Opens the alliance treasure screens within Beast Cage.
	 * 
	 * <p>
	 * <b>Navigation sequence:</b>
	 * <ol>
	 * <li>Tap Alliance Treasure Map button (opens treasure map view)</li>
	 * <li>Tap Ally Treasure button (opens claim screen)</li>
	 * </ol>
	 * 
	 * <p>
	 * This method assumes Pet Adventure is open.
	 */
	private boolean openAllyTreasureScreen() {
		ImageSearchResultData allyTreasure = locateAllyTreasureControl();
		if (!allyTreasure.isFound()) {
			return false;
		}

		logDebug("Opening Ally Treasure screen");
		tapInside(allyTreasure);
		sleepTask(1000);
		return true;
	}

	private ImageSearchResultData locateAllyTreasureControl() {
		// Overnight misses often sat just under the default 90 threshold.
		return templateSearchHelper.locatePattern(
				TemplatesEnum.PETS_ALLY_TREASURE,
				SearchConfig.builder()
						.withMaxAttempts(2)
						.withDelay(300L)
						.withThreshold(PetAdventureMapReturn.THRESHOLD)
						.withCoordinates(PetAdventureMapReturn.AREA.topLeft(), PetAdventureMapReturn.AREA.bottomRight())
						.build());
	}

	/**
	 * Starts idle personal chests that are already on the adventure map.
	 * Ally Treasure is a separate claim and still runs after this. A chest
	 * whose start cannot be confirmed does not change the alliance schedule.
	 */
	private void startPersonalAdventures() {
		int stamina = staminaHelper.getCurrentStamina();
		if (stamina > 0 && stamina < PetAdventureLaunch.STAMINA_PER_CHEST) {
			logInfo("Skipping pet adventure starts; stamina is " + stamina
					+ " and each chest needs " + PetAdventureLaunch.STAMINA_PER_CHEST);
			return;
		}

		int started = 0;
		Set<TemplatesEnum> blocked = EnumSet.noneOf(TemplatesEnum.class);
		for (int attempt = 0; attempt < 4; attempt++) {
			PetAdventureLaunch.Result result = PetAdventureLaunch.startFirstIdle(launchHost(), blocked);
			switch (result.outcome()) {
				case STARTED -> {
					started++;
					if (!returnToMap()) {
						logInfo("Started " + started + " pet adventure(s); the map did not come back.");
						return;
					}
				}
				case NOT_FOUND -> {
					logInfo("Started " + started + " pet adventure(s). No more idle chests are visible.");
					return;
				}
				case NO_ATTEMPTS -> {
					logInfo("Pet adventure attempts are exhausted after starting " + started);
					returnToMap();
					return;
				}
				case INSUFFICIENT_POWER -> {
					logInfo("Pet adventure start blocked by insufficient pet power after starting "
							+ started + ". Alliance treasure claim will still be checked.");
					returnToMap();
					return;
				}
				case NO_FREE_PET -> {
					logInfo("Every available pet is already adventuring after starting " + started
							+ ". Alliance treasure claim will still be checked.");
					returnToMap();
					return;
				}
				case UNKNOWN -> {
					logRetryableWarning("Pet adventure start was not confirmed: " + result.reason()
							+ ". Alliance treasure claim will still be checked.");
					returnToMap();
					return;
				}
				default -> {
					return;
				}
			}
		}
		logInfo("Started " + started + " pet adventure(s)");
	}

	private boolean returnToMap() {
		return PetAdventureMapReturn.returnToMap(new PetAdventureMapReturn.Screen() {
			@Override
			public ImageSearchResultData locateAllyTreasure() {
				return locateAllyTreasureControl();
			}

			@Override
			public void pressBack() {
				PetAllianceTreasuresRoutine.this.pressBack();
				sleepTask(700);
			}
		}).isFound();
	}

	private PetAdventureLaunch.Host launchHost() {
		return new PetAdventureLaunch.Host() {
			@Override
			public List<ImageSearchResultData> locateAll(TemplatesEnum template, SearchConfig config) {
				return templateSearchHelper.locateAllPatterns(template, config);
			}

			@Override
			public ImageSearchResultData locate(TemplatesEnum template) {
				return templateSearchHelper.locatePattern(template, SearchConfigConstants.DEFAULT_SINGLE);
			}

			@Override
			public void tap(ImageSearchResultData hit) {
				tapInside(hit);
			}

			@Override
			public void tapControl(PointData point) {
				tapInside(point, point);
			}

			@Override
			public void sleep(long millis) {
				sleepTask(millis);
			}

			@Override
			public void subtractStamina(int amount) {
				staminaHelper.subtractStamina(amount, false);
			}

			@Override
			public void info(String message) {
				logInfo(message);
			}

			@Override
			public String readPetPowerHint() {
				try {
					return emuManager.readText(
							EMULATOR_NUMBER,
							PetAdventureLaunch.SELECT_PET_HINT.topLeft(),
							PetAdventureLaunch.SELECT_PET_HINT.bottomRight(),
							dev.frostguard.engine.nav.CommonOCRSettings.PET_POWER_HINT_SETTINGS,
							true);
				} catch (Exception exception) {
					dev.frostguard.tasks.diagnostics.TaskControlSignals.rethrowControlSignal(exception);
					return "";
				}
			}

			@Override
			public void back() {
				pressBack();
			}

			@Override
			public boolean runningOverlayVisible() {
				return PetAdventureRunningOverlay.isRunning(
						dev.frostguard.engine.helper.SettledFrameScope.currentOrCapture(emuManager, EMULATOR_NUMBER));
			}
		};
	}

	// ========================================================================
	// CLAIM LOGIC
	// ========================================================================

	/**
	 * Attempts to claim alliance treasure if the claim button is available.
	 * 
	 * <p>
	 * <b>Behavior:</b>
	 * <ul>
	 * <li>If claim button found: Claims treasure, reschedules to next game
	 * reset</li>
	 * <li>If claim button not found: Already claimed, reschedules to next game
	 * reset</li>
	 * </ul>
	 * 
	 * <p>
	 * Always navigates back to previous screen after checking, regardless of
	 * outcome.
	 */
	private void claimTreasureIfAvailable() {
		ImageSearchResultData claimButton = templateSearchHelper.locatePattern(
				TemplatesEnum.PETS_BEAST_ALLIANCE_CLAIM,
				SearchConfigConstants.DEFAULT_SINGLE);

		if (claimButton.isFound()) {
			logInfo("Claim button found - claiming alliance treasure");
			tapInside(claimButton.getPoint(), claimButton.getPoint());
			sleepTask(500); // Wait for claim animation
			rescheduleToGameReset("Alliance treasure claimed successfully");
		} else {
			logInfo("No claimable treasure found - already claimed today");
			rescheduleToGameReset("Treasure already claimed");
		}
	}

	// ========================================================================
	// RESCHEDULING METHODS
	// ========================================================================

	/**
	 * Reschedules the task to the next game reset (00:00 UTC).
	 * 
	 * <p>
	 * Used when treasure is successfully claimed or when no treasure
	 * is available (indicating it was already claimed today).
	 * 
	 * @param reason Descriptive reason for logging purposes
	 */
	private void rescheduleToGameReset(String reason) {
		LocalDateTime nextReset = GameTimeUtils.dailyResetTime();
		reschedule(nextReset);
		logInfo(reason + ". Rescheduling to next game reset: " +
				nextReset.format(DATETIME_FORMATTER));
	}

	/**
	 * Reschedules the task to retry in 5 minutes.
	 * 
	 * <p>
	 * Used when navigation fails (Pets button or Beast Cage not found).
	 * This handles temporary UI issues or feature unavailability.
	 */
	private void rescheduleForRetry(String reason, String situation) {
		LocalDateTime retryTime = LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES);
		String snapshot = TaskDiagnosticSnapshots.capture(
				emuManager, EMULATOR_NUMBER, "petadventurechest", situation, profile);
		reschedule(retryTime);
		logWarning(reason + ". Retrying at " + retryTime.format(TIME_FORMATTER) + "; " + snapshot);
	}
}
