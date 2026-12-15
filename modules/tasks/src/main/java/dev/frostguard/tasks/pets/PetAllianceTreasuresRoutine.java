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
import java.util.List;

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
			rescheduleForRetry();
			return;
		}

		startPersonalAdventures();

		if (!openAllyTreasureScreen()) {
			rescheduleForRetry();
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
		ImageSearchResultData allyTreasure = ImageSearchResultData.miss();
		// Failed Select Pet / power-gate stacks often need more than one Back
		// before the Ally Treasure crate is visible again.
		for (int dismiss = 0; dismiss < 4; dismiss++) {
			allyTreasure = locateAllyTreasureControl();
			if (allyTreasure.isFound()) {
				break;
			}
			logInfo("Ally Treasure not visible yet; dismissing overlay "
					+ (dismiss + 1) + "/4 before retrying locate.");
			pressBack();
			sleepTask(700);
		}
		if (!allyTreasure.isFound()) {
			String snapshot = TaskDiagnosticSnapshots.capture(
					emuManager, EMULATOR_NUMBER, "petadventurechest", "ally-treasure-missing", profile);
			logWarning("Ally Treasure control not found on Pet Adventure screen; "
					+ "alliance claim deferred (not treated as already claimed)"
					+ (snapshot.isBlank() ? "" : "; " + snapshot));
			return false;
		}

		logDebug("Opening Ally Treasure screen");
		tapInside(allyTreasure);
		sleepTask(1000);
		return true;
	}

	private ImageSearchResultData locateAllyTreasureControl() {
		ImageSearchResultData allyTreasure = templateSearchHelper.locatePattern(
				TemplatesEnum.PETS_ALLY_TREASURE,
				SearchConfigConstants.SINGLE_WITH_RETRIES);
		if (allyTreasure.isFound()) {
			return allyTreasure;
		}
		// Overnight misses often sat just under the default 90 threshold.
		return templateSearchHelper.locatePattern(
				TemplatesEnum.PETS_ALLY_TREASURE,
				SearchConfig.builder()
						.withMaxAttempts(3)
						.withDelay(400L)
						.withThreshold(80)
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
		for (int attempt = 0; attempt < 4; attempt++) {
			PetAdventureLaunch.Result result = PetAdventureLaunch.startFirstIdle(launchHost());
			switch (result.outcome()) {
				case STARTED -> {
					started++;
					dismissPersonalAdventureOverlay();
				}
				case NOT_FOUND -> {
					logInfo("Started " + started + " pet adventure(s). No more idle chests are visible.");
					return;
				}
				case NO_ATTEMPTS -> {
					logInfo("Pet adventure attempts are exhausted after starting " + started);
					dismissPersonalAdventureOverlay();
					return;
				}
				case INSUFFICIENT_POWER -> {
					logInfo("Pet adventure start blocked by insufficient pet power after starting "
							+ started + ". Alliance treasure claim will still be checked.");
					dismissPersonalAdventureOverlay();
					return;
				}
				case UNKNOWN -> {
					logRetryableWarning("Pet adventure start was not confirmed: " + result.reason()
							+ ". Alliance treasure claim will still be checked.");
					// Select Pet + power-gate usually need two backs to restore the map.
					dismissPersonalAdventureOverlay();
					return;
				}
				default -> {
					return;
				}
			}
		}
		logInfo("Started " + started + " pet adventure(s)");
	}

	private void dismissPersonalAdventureOverlay() {
		pressBack();
		sleepTask(500);
		pressBack();
		sleepTask(500);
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
							new PointData(80, 980),
							new PointData(640, 1040),
							dev.frostguard.engine.nav.CommonOCRSettings.PET_POWER_HINT_SETTINGS,
							true);
				} catch (Exception exception) {
					return "";
				}
			}

			@Override
			public String readInAdventureSubtitle() {
				try {
					return emuManager.readText(
							EMULATOR_NUMBER,
							new PointData(220, 290),
							new PointData(500, 355),
							dev.frostguard.engine.nav.CommonOCRSettings.BUTTON_LABEL_SETTINGS,
							true);
				} catch (Exception exception) {
					return "";
				}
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
	private void rescheduleForRetry() {
		LocalDateTime retryTime = LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES);
		reschedule(retryTime);
		logWarning("Navigation failed. Retrying at " + retryTime.format(TIME_FORMATTER));
	}
}
