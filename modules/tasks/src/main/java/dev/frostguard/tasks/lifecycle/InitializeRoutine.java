package dev.frostguard.tasks.lifecycle;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.LoggedInElsewhereException;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.error.ProfileInReconnectStateException;
import dev.frostguard.engine.error.StartupCaptureException;
import dev.frostguard.engine.helper.LoggedInElsewhereClassifier;
import dev.frostguard.engine.schedule.LoggedInElsewherePolicy;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.helper.CharacterSwitchHelper;
import dev.frostguard.engine.helper.EventDialogBlocker;
import dev.frostguard.engine.helper.FishingMinigameExit;
import dev.frostguard.engine.helper.GuideHand;
import dev.frostguard.engine.helper.WelcomeBackDialog;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.detection.CloseCrossDetector;
import dev.frostguard.vision.match.OpenCvPatternLocator;
import dev.frostguard.vision.ocr.OcrException;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDateTime;

/**
 * Initialize task that starts the bot and prepares the game for automation.
 * 
 * <p>
 * This task is the first task executed when the bot starts and performs
 * critical initialization:
 * <ul>
 * <li>Ensures the emulator is running (launches if needed)</li>
 * <li>Verifies Whiteout Survival is installed</li>
 * <li>Launches the game if not already running</li>
 * <li>Waits for home or world screen to appear</li>
 * <li>Reads initial stamina value from profile</li>
 * </ul>
 * 
 * <p>
 * <b>Unique Behavior:</b>
 * <ul>
 * <li>This task does NOT reschedule after execution</li>
 * <li>Sets recurring=false on start to prevent re-execution</li>
 * <li>Unknown in-game startup overlays receive one foreground-owned Back recovery</li>
 * <li>Persistent blockers pause the profile until a conservative retry time</li>
 * <li>Exception on success: Task completes without rescheduling</li>
 * </ul>
 * 
 * <p>
 * <b>Error Handling:</b>
 * <ul>
 * <li>Emulator not running after two launches and a forced close: pauses the profile</li>
 * <li>Game not installed: rechecks, then pauses the profile for a cooldown</li>
 * <li>Reconnect state detected: Throws ProfileInReconnectStateException</li>
 * <li>Home screen not found: Tries one bounded in-game Back action, then pauses the profile</li>
 * <li>Verified Google Play redirect: Requires operator action and releases the
 * emulator slot during a profile cooldown</li>
 * </ul>
 */
public class InitializeRoutine extends DelayedTask {

	// ========== Home Screen Detection Constants ==========
	private static final int MAX_HOME_SCREEN_ATTEMPTS = 10;
	private static final int MAX_STARTUP_BOOT_WAITS = 96;
	private static final int STARTUP_BOOT_LOG_INTERVAL = 12;
	private static final int RESOURCE_DOWNLOAD_TIMEOUT_MINUTES = 10;
	private static final int RESOURCE_DOWNLOAD_POLL_DELAY_MS = 5000;
	private static final int MAX_RESOURCE_DOWNLOAD_ATTEMPTS =
			RESOURCE_DOWNLOAD_TIMEOUT_MINUTES * 60_000 / RESOURCE_DOWNLOAD_POLL_DELAY_MS;
	private static final int RESOURCE_DOWNLOAD_PROGRESS_LOG_INTERVAL = 12;
	// "You're getting popular!" ribbon + blue Amazing! dismiss control on 720x1280.
	private static final PointData GETTING_POPULAR_TITLE_AREA_TOP_LEFT = new PointData(120, 250);
	private static final PointData GETTING_POPULAR_TITLE_AREA_BOTTOM_RIGHT = new PointData(600, 430);
	private static final PointData GETTING_POPULAR_AMAZING_AREA_TOP_LEFT = new PointData(150, 760);
	private static final PointData GETTING_POPULAR_AMAZING_AREA_BOTTOM_RIGHT = new PointData(570, 920);
	private static final PointData UPDATE_TITLE_AREA_TOP_LEFT = new PointData(250, 250);
	private static final PointData UPDATE_TITLE_AREA_BOTTOM_RIGHT = new PointData(470, 350);
	private static final PointData UPDATE_BUTTON_AREA_TOP_LEFT = new PointData(200, 850);
	private static final PointData UPDATE_BUTTON_AREA_BOTTOM_RIGHT = new PointData(520, 1050);
	private static final AreaData CLOSEABLE_OVERLAY_SEARCH_AREA = AreaData.of(540, 20, 719, 280);
	private static final int MAX_CLOSEABLE_OVERLAY_CENTER_Y = 240;
	private static final int UPDATE_PATTERN_THRESHOLD = 90;
	private static final int UPDATE_POSTCONDITION_TIMEOUT_MINUTES = 10;
	private static final int UPDATE_POSTCONDITION_POLL_DELAY_MS = 5000;
	private static final int MAX_UPDATE_POSTCONDITION_ATTEMPTS =
			UPDATE_POSTCONDITION_TIMEOUT_MINUTES * 60_000 / UPDATE_POSTCONDITION_POLL_DELAY_MS;
	private static final int UPDATE_PROGRESS_LOG_INTERVAL = 12;
	private static final String GOOGLE_PLAY_PACKAGE = "com.android.vending";
	private static final int MAX_WELCOME_BACK_DISMISSALS = 3;
	private static final int MAX_GETTING_POPULAR_DISMISSALS = 2;
	private static final int MAX_CLOSEABLE_OVERLAY_DISMISSALS = 3;
	private static final int MAX_TREK_EXIT_HINT_DISMISSALS = 3;
	private static final int MAX_FORMATION_CONFIRMATION_DISMISSALS = 3;
	private static final int MAX_SYSTEM_UI_ANR_DISMISSALS = 2;
	private static final int MAX_TREK_HUB_BACKS = 3;
	/** Story chapters can follow each other, so more than one Skip may be needed. */
	private static final int MAX_STORY_SCENE_SKIPS = 5;
	/** The December 2026 Wish Station scene had four messages. */
	private static final int MAX_CHAT_SCENE_TAPS = 12;
	private static final int CHAT_SCENE_SETTLE_MS = 1800;
	private static final int GUIDE_STEP_SETTLE_MS = 1500;
	private static final int UNKNOWN_BLOCKER_BACK_SETTLE_MS = 2000;
	private static final int MAX_UNKNOWN_BLOCKER_POSTCONDITION_ATTEMPTS = 3;
	private static final int STARTUP_PATTERN_THRESHOLD = 90;

	// ========== Instance State ==========
	private int unknownBlockerBackAttempts = 0;
	private int welcomeBackDismissals = 0;
	private int startupBootWaits = 0;
	private int gettingPopularDismissals = 0;
	private int closeableOverlayDismissals = 0;
	private int trekExitHintDismissals = 0;
	private int formationConfirmationDismissals = 0;
	private int systemUiAnrDismissals = 0;
	private int launcherRelaunches = 0;
	private int trekHubBacks = 0;
	private int storySceneSkips = 0;
	private int chatSceneTaps = 0;
	private String lastVerifiedStartupState = "initialization started";
	private RawImageData lastStartupFrame;
	private final DiagnosticSnapshotStore startupSnapshots = DiagnosticSnapshotStore.forCurrentWorkspace();

	/**
	 * Helper for character switching operations.
	 */
	private CharacterSwitchHelper characterSwitchHelper;

	/**
	 * Constructs a new InitializeRoutine.
	 *
	 * @param profile     the profile this task belongs to
	 * @param tpDailyTask the task type enum
	 */
	public InitializeRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
		super(profile, tpDailyTask);
		// Initialize character switch helper
		this.characterSwitchHelper = new CharacterSwitchHelper(emuManager, EMULATOR_NUMBER, profile);
	}

	/**
	 * Main execution method for initialization.
	 * 
	 * <p>
	 * Flow:
	 * <ol>
	 * <li>Set recurring=false (one-time execution by default)</li>
	 * <li>Ensure emulator is running</li>
	 * <li>Verify game is installed</li>
	 * <li>Launch game if needed</li>
	 * <li>Wait for home/world screen</li>
	 * <li>Update initial stamina value</li>
	 * </ol>
	 * 
	 * <p>
	 * <b>No Reschedule:</b>
	 * This task intentionally does not call reschedule(). It either:
	 * <ul>
	 * <li>Completes successfully (recurring=false, task stops)</li>
	 * <li>Throws a bounded cooldown exception (queue persists the retry)</li>
	 * </ul>
	 * 
	 * @throws ProfileCooldownException         if game is not installed
	 * @throws ProfileInReconnectStateException if profile needs reconnection
	 */
	@Override
	public boolean acceptsInjections() {
		return false;
	}

	@Override
	protected void execute() {
		lastStartupFrame = null;
		unknownBlockerBackAttempts = 0;
		welcomeBackDismissals = 0;
		startupBootWaits = 0;
		gettingPopularDismissals = 0;
		closeableOverlayDismissals = 0;
		trekExitHintDismissals = 0;
		formationConfirmationDismissals = 0;
		systemUiAnrDismissals = 0;
		launcherRelaunches = 0;
		trekHubBacks = 0;
		setRecurring(false);

		boolean homeReady = emuManager.runStaggeredStartup(EMULATOR_NUMBER, () -> {
			ensureEmulatorRunning();
			ensureGameInstalled();
			ensureGameRunning();
			return waitForHomeScreen();
		});

		if (!homeReady) {
			// A blocking startup state already selected and logged its bounded outcome.
			return;
		}
		
		// Verify and switch character if needed (before reading stamina)
		if (!verifyAndSwitchCharacter()) {
			// Character verification/switching failed - already handled
			return;
		}
		
		// All checks passed - complete initialization
		handleInitializationSuccess();
	}

	/**
	 * Ensures the emulator is running through the bounded {@link EmulatorStartup} launches.
	 * The queue reuses this instance after closing the emulator, so every run checks again.
	 */
	private void ensureEmulatorRunning() {
		logInfo("Checking emulator status...");
		new EmulatorStartup(EmulatorStartup.Emulator.of(emuManager, EMULATOR_NUMBER), EMULATOR_NUMBER,
				profile.getName(), EmulatorStartup.Log.of(this), this::sleepTask, this::checkPreemption)
				.ensureRunning();
		lastVerifiedStartupState = "emulator running";
		logInfo("Emulator is running.");
	}

	/**
	 * Verifies that Whiteout Survival is installed on the emulator.
	 *
	 * @throws ProfileCooldownException if the game is still missing after the rechecks
	 */
	private void ensureGameInstalled() {
		GameInstallCheck.ensureInstalled(
				() -> emuManager.isGameInstalled(EMULATOR_NUMBER),
				EMULATOR_NUMBER,
				EmulatorStartup.Log.of(this),
				this::sleepTask,
				this::checkPreemption);
		lastVerifiedStartupState = "game installed";
	}

	/**
	 * Ensures the game is running, launching it if necessary.
	 * 
	 * <p>
	 * Checks if Whiteout Survival is currently running. If not, launches
	 * the game and waits for it to start.
	 */
	private void ensureGameRunning() {
		String gamePackage = EmulatorController.GAME.getPackageName();
		if (!emuManager.isPackageRunning(EMULATOR_NUMBER, gamePackage)) {
			logInfo("Whiteout Survival is not running. Launching the game...");
			emuManager.launchApp(EMULATOR_NUMBER, gamePackage);
			// Short settle before staggered ADB polling (or fixed-delay launch serialization) continues.
			sleepTask(2000);
			lastVerifiedStartupState = "game launch requested";
		} else {
			lastVerifiedStartupState = "game foreground package verified";
			logInfo("Whiteout Survival is already running. Waiting 2 seconds for the screen to settle.");
			sleepTask(2000);
		}
	}

	private RawImageData captureStartupFrame(String inspection) {
		String serial;
		try {
			serial = emuManager.getDeviceSerial(EMULATOR_NUMBER);
		} catch (RuntimeException failure) {
			serial = "unavailable (" + failure.getClass().getSimpleName() + ")";
		}
		RawImageData frame = StartupCaptureRetry.capture(
				new StartupCaptureRetry.CaptureContext(
						EMULATOR_NUMBER, serial, inspection, lastVerifiedStartupState),
				() -> emuManager.captureScreen(EMULATOR_NUMBER),
				// A partial screencap during boot is retried. Pausing on the first
				// attempt stops Initialize before the fresh frame is taken.
				this::logRetryableWarning,
				this::sleepTask);
		// Keep the last usable frame when ADB returns null so Welcome back and
		// other dialog checks can still inspect the decision screen.
		if (usableStartupFrame(frame)) {
			lastStartupFrame = frame;
		}
		return frame;
	}

	private static boolean usableStartupFrame(RawImageData frame) {
		return StartupBlockerSnapshots.usable(frame);
	}

	/**
	 * Waits for the home or world screen to appear.
	 * 
	 * <p>
	 * Continuously searches for home/world screen indicators up to
	 * MAX_HOME_SCREEN_ATTEMPTS. If a reconnect popup is detected, throws
	 * ProfileInReconnectStateException.
	 * 
	 * <p>
	 * If home screen is not found after all attempts, one Android Back recovery is
	 * allowed only while Whiteout Survival is verified in the foreground. A
	 * remaining blocker enters a profile cooldown and releases the emulator slot.
	 *
	 * <p>
	 * A verified update dialog uses only its detected button, then waits for a
	 * fresh known postcondition. Only a proven Google Play foreground redirect bypasses the
	 * generic startup recovery and escalates immediately.
	 *
	 * <p>
	 * The bounded unknown-overlay path:
	 * <ul>
	 * <li>Verifies that the game owns the foreground window</li>
	 * <li>Sends Android Back at most once</li>
	 * <li>Allows verified startup handlers to reveal a fresh home/world postcondition</li>
	 * <li>Otherwise stops only the game and enters a profile cooldown</li>
	 * </ul>
	 * 
	 * <p>
	 * If home screen is found, returns true to allow caller to proceed with
	 * character verification and initialization.
	 * 
	 * @return true if home screen was found, false if not found after max attempts
	 * @throws ProfileInReconnectStateException if reconnect popup detected
	 */
	private boolean waitForHomeScreen() {
		int attempts = 0;
		boolean homeScreenFound = false;

		while (attempts < MAX_HOME_SCREEN_ATTEMPTS) {
			if (searchForHomeScreen()) {
				homeScreenFound = true;
				lastVerifiedStartupState = "home/world screen";
				logInfo("Home screen found.");
				break;
			}

			checkForReconnectState();

			ResourceDownloadResult downloadResult = downloadRequiredResources();
			if (downloadResult == ResourceDownloadResult.COMPLETED) {
				homeScreenFound = true;
				logInfo("Home screen found after required resource download.");
				break;
			}
			if (downloadResult == ResourceDownloadResult.TIMED_OUT) {
				deferResourceDownloadTimeout();
			}

			if (dismissVerifiedStartupDialog()) {
				sleepTask(2000);
				attempts++;
				continue;
			}

			MandatoryUpdateResult updateResult = followMandatoryUpdateIfPresent();
			if (updateResult == MandatoryUpdateResult.COMPLETED) {
				homeScreenFound = true;
				logInfo("Home screen found after the game update flow.");
				break;
			}

			if (dismissVerifiedStartupDialog()) {
				sleepTask(2000);
				attempts++;
				continue;
			}

			// A content-update splash is still booting. Waiting there is not a failure,
			// and a warning would pause the queue before the download finishes.
			if (startupStillBooting(lastStartupFrame) && startupBootWaits < MAX_STARTUP_BOOT_WAITS) {
				startupBootWaits++;
				if (startupBootWaits == 1 || startupBootWaits % STARTUP_BOOT_LOG_INTERVAL == 0) {
					logInfo("Game is still booting. Waiting 5 seconds for the startup screen to finish.");
				}
				sleepTask(5000);
				continue;
			}

			// The splash can become Welcome back during the checks above. Look once
			// more before recording a retry, using a fresh frame.
			if (dismissVerifiedStartupDialog()) {
				sleepTask(2000);
				attempts++;
				continue;
			}

			// This retry is expected while startup settles. Keep it at INFO so a
			// still-booting screen does not look like an actionable failure; the
			// terminal unknown-blocker path remains an error.
			logInfo("Home screen not found on an unsupported startup screen. "
					+ "Waiting 5 seconds for a passive state change before retrying...");
			sleepTask(5000);
			attempts++;
		}

		if (!homeScreenFound) {
			return recoverUnknownStartupBlocker();
		}
		
		return true;
	}

	private MandatoryUpdateResult followMandatoryUpdateIfPresent() {
		MandatoryUpdateInspection inspection;
		try {
			RawImageData capture = captureStartupFrame("mandatory-update dialog inspection");
			if (capture == null) {
				return MandatoryUpdateResult.NOT_PRESENT;
			}
			inspection = inspectMandatoryUpdate(capture);
		} catch (StartupCaptureException ex) {
			throw ex;
		} catch (RuntimeException ex) {
			logDebug("Mandatory-update screen inspection unavailable: " + ex.getMessage());
			return MandatoryUpdateResult.NOT_PRESENT;
		}

		MandatoryUpdateScreenClassifier.Evidence evidence = inspection.evidence();
		if (!evidence.detected()) {
			return MandatoryUpdateResult.NOT_PRESENT;
		}

		logInfo("Mandatory game update dialog and its action were verified. "
				+ evidence.technicalSummary());
		lastVerifiedStartupState = "mandatory in-game update dialog and button";
		if (!tapInside(inspection.updateButton())) {
			deferUnverifiedUpdatePostcondition(
					"The detected Update button could not be tapped safely.",
					evidence.technicalSummary());
		}
		logInfo("Tapped the detected in-game Update button. Waiting for a verified fresh postcondition.");
		lastVerifiedStartupState = "mandatory in-game Update action sent";
		return observeUpdatePostcondition(evidence);
	}

	private MandatoryUpdateResult observeUpdatePostcondition(
			MandatoryUpdateScreenClassifier.Evidence updateEvidence) {
		for (int attempt = 1; attempt <= MAX_UPDATE_POSTCONDITION_ATTEMPTS; attempt++) {
			sleepTask(UPDATE_POSTCONDITION_POLL_DELAY_MS);

			if (searchForHomeScreen()) {
				lastVerifiedStartupState = "home/world screen after update";
				logInfo("Game update flow returned to the home/world screen without operator action.");
				return MandatoryUpdateResult.COMPLETED;
			}
			checkForReconnectState();

			ResourceDownloadResult downloadResult = downloadRequiredResources();
			if (downloadResult == ResourceDownloadResult.COMPLETED) {
				return MandatoryUpdateResult.COMPLETED;
			}
			if (downloadResult == ResourceDownloadResult.TIMED_OUT) {
				deferUnverifiedUpdatePostcondition(
						"Required resources did not finish after the game update action.",
						updateEvidence.technicalSummary());
			}

			if (dismissWelcomeBackIfPresent()) {
				logInfo("Verified Welcome back dialog dismissed during the game update flow.");
				continue;
			}
			if (dismissGettingPopularIfPresent()) {
				logInfo("Verified Getting Popular dialog dismissed during the game update flow.");
				continue;
			}
			if (dismissFormationConfirmationIfPresent()) {
				logInfo("Verified formation Confirmation Exit during the game update flow.");
				continue;
			}
			if (dismissCloseableStartupOverlayIfPresent()) {
				logInfo("Verified closeable startup overlay dismissed during the game update flow.");
				continue;
			}
			if (dismissTrekExitHintIfPresent()) {
				logInfo("Verified Trek exit hint dismissed during the game update flow.");
				continue;
			}

			RawImageData freshFrame = captureStartupFrame("post-update foreground screen inspection");
			StoreRedirectEvidence storeRedirect = inspectStoreRedirect(freshFrame);
			if (storeRedirect.detected()) {
				lastVerifiedStartupState = "Google Play foreground after in-game Update action";
				deferPlayStoreRedirect(updateEvidence, storeRedirect);
			}

			if (attempt % UPDATE_PROGRESS_LOG_INTERVAL == 0) {
				logInfo("Game update postcondition is still pending ("
						+ attempt * UPDATE_POSTCONDITION_POLL_DELAY_MS / 1000
						+ " seconds elapsed). No unverified screen input was sent.");
			}
		}

		deferUnverifiedUpdatePostcondition(
				"The Update action did not reach a known safe postcondition within "
						+ UPDATE_POSTCONDITION_TIMEOUT_MINUTES + " minutes.",
				updateEvidence.technicalSummary());
		return MandatoryUpdateResult.NOT_PRESENT;
	}

	private MandatoryUpdateInspection inspectMandatoryUpdate(RawImageData capture) {
		if (capture == null) {
			return new MandatoryUpdateInspection(
					MandatoryUpdateScreenClassifier.inspect(null, false, 0, false, 0),
					new ImageSearchResultData());
		}
		ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
				capture,
				TemplatesEnum.GAME_START_MANDATORY_UPDATE_TITLE.getTemplate(),
				UPDATE_TITLE_AREA_TOP_LEFT,
				UPDATE_TITLE_AREA_BOTTOM_RIGHT,
				UPDATE_PATTERN_THRESHOLD);
		ImageSearchResultData updateButton = OpenCvPatternLocator.locatePattern(
				capture,
				TemplatesEnum.GAME_START_MANDATORY_UPDATE_BUTTON.getTemplate(),
				UPDATE_BUTTON_AREA_TOP_LEFT,
				UPDATE_BUTTON_AREA_BOTTOM_RIGHT,
				UPDATE_PATTERN_THRESHOLD);
		return new MandatoryUpdateInspection(
				MandatoryUpdateScreenClassifier.inspect(
						ImageConverter.toBufferedImage(capture),
						title.isFound(), title.getMatchScore(),
						updateButton.isFound(), updateButton.getMatchScore()),
				updateButton);
	}

	private boolean dismissVerifiedStartupDialog() {
		raiseLoggedInElsewhereIfPresent();
		if (dismissWelcomeBackIfPresent()) {
			logInfo("Verified Welcome back dialog dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissGettingPopularIfPresent()) {
			logInfo("Verified Getting Popular dialog dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissFormationConfirmationIfPresent()) {
			logInfo("Verified formation Confirmation Exit dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissSystemUiAnrIfPresent()) {
			logInfo("Verified System UI ANR Close app dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (relaunchGameIfNotOnScreen()) {
			logInfo("Game relaunch requested. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissTrekHubIfPresent()) {
			logInfo("Verified trek hub Back dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissJourneyOfLightLaunchPromoIfPresent()) {
			logInfo("Verified Journey of Light launch promo dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissArenaExpeditionScreenIfPresent()) {
			logInfo("Verified Arena of Expedition tutorial/recovery dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissExplorationScreenIfPresent()) {
			logInfo("Verified Exploration back arrow dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (skipStorySceneIfPresent()) {
			logInfo("Verified story scene Skip tapped. Waiting for home/world postcondition.");
			return true;
		}
		if (advanceChatSceneIfPresent()) {
			logInfo("Verified chat scene advanced. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissCloseableStartupOverlayIfPresent()) {
			logInfo("Verified closeable startup overlay dismissed. Waiting for home/world postcondition.");
			return true;
		}
		if (dismissTrekExitHintIfPresent()) {
			logInfo("Verified Trek exit hint dismissed. Waiting for a fresh home/world postcondition.");
			return true;
		}
		return false;
	}

	private boolean dismissWelcomeBackIfPresent() {
		if (welcomeBackDismissals >= MAX_WELCOME_BACK_DISMISSALS) {
			return false;
		}

		RawImageData capture = captureStartupFrame("Welcome back dialog inspection");
		// Home/world inspection often already holds the Welcome back frame; ADB
		// can fail the follow-up capture and skip dismissal while the decision
		// snapshot still shows Confirm.
		if (capture == null && usableStartupFrame(lastStartupFrame)) {
			capture = lastStartupFrame;
			logInfo("Welcome back inspection reused the last startup frame after a capture miss.");
		}
		if (capture == null) {
			return false;
		}
		WelcomeBackDialog.Evidence evidence = WelcomeBackDialog.inspect(capture);
		if (!evidence.detected()) {
			return false;
		}
		ImageSearchResultData title = evidence.title();
		ImageSearchResultData confirm = evidence.confirm();

		lastVerifiedStartupState = "Welcome back dialog and Confirm button";
		logInfo("Welcome back startup dialog and Confirm action verified"
				+ "; titlePattern=" + String.format(java.util.Locale.ROOT, "%.1f", title.getMatchScore())
				+ "%"
				+ "; confirmPattern=" + String.format(java.util.Locale.ROOT, "%.1f", confirm.getMatchScore())
				+ "%");
		if (!tapInside(confirm)) {
			logWarning("Verified Welcome back Confirm area was unavailable for a safe tap; no fallback input sent.");
			return false;
		}
		welcomeBackDismissals++;
		lastVerifiedStartupState = "Welcome back Confirm action sent";
		return true;
	}

	private boolean dismissGettingPopularIfPresent() {
		if (gettingPopularDismissals >= MAX_GETTING_POPULAR_DISMISSALS) {
			return false;
		}

		RawImageData capture = captureStartupFrame("Getting Popular dialog inspection");
		if (capture == null) {
			return false;
		}
		ImageSearchResultData title = OpenCvPatternLocator.locatePattern(
				capture,
				TemplatesEnum.GAME_START_GETTING_POPULAR_TITLE.getTemplate(),
				GETTING_POPULAR_TITLE_AREA_TOP_LEFT,
				GETTING_POPULAR_TITLE_AREA_BOTTOM_RIGHT,
				UPDATE_PATTERN_THRESHOLD);
		ImageSearchResultData amazing = OpenCvPatternLocator.locatePattern(
				capture,
				TemplatesEnum.GAME_START_GETTING_POPULAR_AMAZING_BUTTON.getTemplate(),
				GETTING_POPULAR_AMAZING_AREA_TOP_LEFT,
				GETTING_POPULAR_AMAZING_AREA_BOTTOM_RIGHT,
				UPDATE_PATTERN_THRESHOLD);
		if (!title.isFound() || !amazing.isFound()) {
			return false;
		}

		gettingPopularDismissals++;
		lastVerifiedStartupState = "Getting Popular dialog and Amazing button";
		logInfo("Getting Popular startup dialog and Amazing action verified from one fresh frame"
				+ "; titlePattern=" + String.format(java.util.Locale.ROOT, "%.1f", title.getMatchScore())
				+ "%"
				+ "; amazingPattern=" + String.format(java.util.Locale.ROOT, "%.1f", amazing.getMatchScore())
				+ "%"
				+ "; dismissal=" + gettingPopularDismissals + "/" + MAX_GETTING_POPULAR_DISMISSALS);
		if (!tapInside(amazing)) {
			logWarning("Verified Getting Popular Amazing area was unavailable for a safe tap; "
					+ "sending Android Back as the operator-confirmed fallback.");
			pressBack();
			lastVerifiedStartupState = "Getting Popular Android Back fallback sent";
			return true;
		}
		lastVerifiedStartupState = "Getting Popular Amazing action sent";
		return true;
	}

	/**
	 * Story scenes (a survivor talking over the city) hide every home anchor, ignore Android
	 * Back, and return on each launch until they are skipped.
	 */
	private boolean skipStorySceneIfPresent() {
		if (storySceneSkips >= MAX_STORY_SCENE_SKIPS) {
			return false;
		}
		RawImageData capture = captureStartupFrame("story scene Skip inspection");
		if (capture == null) {
			return false;
		}
		ImageSearchResultData skip = locateStorySceneSkip(capture);
		if (!skip.isFound()) {
			return false;
		}

		storySceneSkips++;
		lastVerifiedStartupState = "story scene with Skip control";
		logInfo("Story scene verified from a fresh frame; skipScore="
				+ String.format(java.util.Locale.ROOT, "%.1f", skip.getMatchScore())
				+ "%; skip=" + storySceneSkips + "/" + MAX_STORY_SCENE_SKIPS + ".");
		if (!tapInside(skip)) {
			logWarning("Verified story Skip area was unavailable for a safe tap; no fallback input sent.");
			return false;
		}
		lastVerifiedStartupState = "story scene Skip action sent";
		return true;
	}

	/** Never finds a Skip on a dialog whose choice is left to the operator. */
	static ImageSearchResultData locateStorySceneSkip(RawImageData capture) {
		if (EventDialogBlocker.detect(capture).isPresent()) {
			return new ImageSearchResultData(false, null, 0.0);
		}
		return OpenCvPatternLocator.locatePattern(
				capture,
				TemplatesEnum.SKIP_TUTORIAL_BUTTON.getTemplate(),
				CommonGameAreas.STARTUP_STORY_SKIP_AREA.topLeft(),
				CommonGameAreas.STARTUP_STORY_SKIP_AREA.bottomRight(),
				STARTUP_PATTERN_THRESHOLD);
	}

	/**
	 * Chat-style story scenes have no Skip control. Each tap shows the next message, and the scene
	 * restarts from the first one on every launch, so it is tapped through in a single pass.
	 */
	private boolean advanceChatSceneIfPresent() {
		int taps = ChatSceneClassifier.advance(
				() -> captureStartupFrame("chat scene inspection"),
				() -> {
					lastVerifiedStartupState = "chat-style story scene message";
					tapInside(CommonGameAreas.STARTUP_CHAT_ADVANCE_TAP_AREA);
					sleepTask(CHAT_SCENE_SETTLE_MS);
				},
				MAX_CHAT_SCENE_TAPS - chatSceneTaps);
		if (taps == 0) {
			return false;
		}
		chatSceneTaps += taps;
		lastVerifiedStartupState = "chat-style story scene advanced";
		logInfo("Chat scene messages tapped through=" + taps
				+ "; total=" + chatSceneTaps + "/" + MAX_CHAT_SCENE_TAPS + ".");
		return true;
	}

	private boolean dismissCloseableStartupOverlayIfPresent() {
		if (closeableOverlayDismissals >= MAX_CLOSEABLE_OVERLAY_DISMISSALS) {
			return false;
		}

		RawImageData capture = captureStartupFrame("closeable startup overlay inspection");
		if (capture == null) {
			return false;
		}
		CloseCrossDetector.Detection detectedClose = locateCloseableStartupControls(capture)
				.stream()
				.findFirst()
				.orElse(null);
		if (detectedClose == null) {
			return false;
		}
		return dismissDetectedCloseableStartupOverlay(detectedClose);
	}

	private boolean dismissDetectedCloseableStartupOverlay(CloseCrossDetector.Detection detectedClose) {
		ImageSearchResultData close = ImageSearchResultData.hit(
				detectedClose.center().getX(), detectedClose.center().getY(), detectedClose.score(),
				detectedClose.width(), detectedClose.height());

		closeableOverlayDismissals++;
		lastVerifiedStartupState = "closeable startup overlay and concrete close control";
		logInfo("Closeable startup overlay verified from a fresh frame"
				+ "; closeCrossScore="
				+ String.format(java.util.Locale.ROOT, "%.1f", close.getMatchScore())
				+ "%"
				+ "; dismissal=" + closeableOverlayDismissals
				+ "/" + MAX_CLOSEABLE_OVERLAY_DISMISSALS + ".");
		if (!tapInside(close)) {
			logWarning("Verified startup-overlay close area was unavailable for a safe tap; no fallback input sent.");
			return false;
		}
		lastVerifiedStartupState = "closeable startup overlay close action sent";
		logInfo("Tapped the verified startup-overlay close control; waiting for a fresh home/world postcondition.");
		return true;
	}

	static java.util.List<CloseCrossDetector.Detection> locateCloseableStartupControls(RawImageData capture) {
		return CloseCrossDetector.locate(capture, CLOSEABLE_OVERLAY_SEARCH_AREA)
				.stream()
				.filter(candidate -> candidate.center().getY() <= MAX_CLOSEABLE_OVERLAY_CENTER_Y)
				.toList();
	}

	private boolean dismissTrekExitHintIfPresent() {
		if (trekExitHintDismissals >= MAX_TREK_EXIT_HINT_DISMISSALS) {
			return false;
		}

		RawImageData capture = captureStartupFrame("lower Trek exit-hint inspection");
		if (capture == null) {
			return false;
		}

		TrekExitHintClassifier.Evidence evidence;
		try {
			String ocrText = emuManager.readText(
					EMULATOR_NUMBER,
					CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.topLeft(),
					CommonGameAreas.STARTUP_EXIT_HINT_OCR_AREA.bottomRight(),
					CommonOCRSettings.STARTUP_EXIT_HINT_SETTINGS,
					true);
			evidence = TrekExitHintClassifier.inspect(ocrText);
		} catch (IOException | OcrException | RuntimeException exception) {
			logDebug("Lower startup exit-hint OCR unavailable: " + exception.getMessage());
			return false;
		}
		if (!evidence.detected()) {
			return false;
		}

		trekExitHintDismissals++;
		lastVerifiedStartupState = "Trek exit hint in lower band";
		logInfo("Trek exit hint verified from one fresh lower-band frame"
				+ "; normalizedEvidence='" + evidence.normalizedText() + "'"
				+ "; dismissal=" + trekExitHintDismissals + "/" + MAX_TREK_EXIT_HINT_DISMISSALS + ".");
		tapInside(CommonGameAreas.STARTUP_EXIT_HINT_TAP_AREA);
		lastVerifiedStartupState = "Trek lower-centre exit action sent";
		logInfo("Tapped the verified lower-centre Trek exit-hint area; outcome pending a fresh home/world frame.");
		return true;
	}

	private boolean dismissFormationConfirmationIfPresent() {
		if (formationConfirmationDismissals >= MAX_FORMATION_CONFIRMATION_DISMISSALS) {
			return false;
		}
		RawImageData capture = captureStartupFrame("formation Confirmation inspection");
		if (capture == null && usableStartupFrame(lastStartupFrame)) {
			capture = lastStartupFrame;
		}
		if (capture == null) {
			return false;
		}
		FormationConfirmationDialog.Evidence evidence = FormationConfirmationDialog.inspect(capture);
		if (!evidence.detected()) {
			return false;
		}
		formationConfirmationDismissals++;
		lastVerifiedStartupState = "formation Confirmation and Exit";
		logInfo("Formation Confirmation verified; tapping Exit (discard)"
				+ "; titlePattern="
				+ String.format(java.util.Locale.ROOT, "%.1f", evidence.title().getMatchScore()) + "%"
				+ "; exitPattern="
				+ String.format(java.util.Locale.ROOT, "%.1f", evidence.exit().getMatchScore()) + "%"
				+ "; dismissal=" + formationConfirmationDismissals + "/"
				+ MAX_FORMATION_CONFIRMATION_DISMISSALS);
		if (!tapInside(evidence.exit())) {
			logWarning("Formation Confirmation Exit unavailable; Save and Exit is never used.");
			return false;
		}
		lastVerifiedStartupState = "formation Confirmation Exit sent";
		return true;
	}

	private boolean dismissSystemUiAnrIfPresent() {
		if (systemUiAnrDismissals >= MAX_SYSTEM_UI_ANR_DISMISSALS) {
			return false;
		}
		RawImageData capture = captureStartupFrame("System UI ANR inspection");
		if (capture == null && usableStartupFrame(lastStartupFrame)) {
			capture = lastStartupFrame;
		}
		if (capture == null) {
			return false;
		}
		SystemUiAnrDialog.Evidence evidence = SystemUiAnrDialog.inspect(capture);
		if (!evidence.detected()) {
			return false;
		}
		systemUiAnrDismissals++;
		lastVerifiedStartupState = "System UI ANR and Close app";
		logInfo("System UI ANR verified; tapping Close app"
				+ "; dismissal=" + systemUiAnrDismissals + "/" + MAX_SYSTEM_UI_ANR_DISMISSALS);
		if (!tapInside(evidence.closeApp())) {
			logWarning("System UI Close app area unavailable; no Wait fallback.");
			return false;
		}
		sleepTask(2000);
		if (!isGameForeground()) {
			logInfo("Relaunching Whiteout Survival after System UI Close app.");
			emuManager.launchApp(EMULATOR_NUMBER, EmulatorController.GAME.getPackageName());
			sleepTask(10_000);
		}
		lastVerifiedStartupState = "System UI Close app sent";
		return true;
	}

	/**
	 * Relaunches the game when it has left the screen during startup. The Search games
	 * template only covers the LDPlayer launcher; the MuMu launcher scored 27% against it
	 * (21 Dec 2026), so a lost foreground focus is accepted as evidence on its own.
	 */
	private boolean relaunchGameIfNotOnScreen() {
		if (launcherRelaunches >= StartupRecoveryPolicy.MAX_GAME_RELAUNCHES) {
			return false;
		}
		RawImageData capture = captureStartupFrame("Android launcher inspection");
		if (capture == null && usableStartupFrame(lastStartupFrame)) {
			capture = lastStartupFrame;
		}
		boolean launcherVisible = capture != null && AndroidLauncherScreen.inspect(capture).detected();
		boolean gameForeground = !launcherVisible && gameForegroundOrAssumed();
		if (!StartupRecoveryPolicy.shouldRelaunchGame(launcherVisible, gameForeground, launcherRelaunches)) {
			return false;
		}
		launcherRelaunches++;
		lastVerifiedStartupState = launcherVisible
				? "Android launcher Search games"
				: "Whiteout Survival not in the foreground window";
		logInfo((launcherVisible
				? "Android launcher verified from Search games"
				: "Whiteout Survival does not own the foreground window")
				+ "; relaunching Whiteout Survival"
				+ "; attempt=" + launcherRelaunches + "/" + StartupRecoveryPolicy.MAX_GAME_RELAUNCHES);
		emuManager.launchApp(EMULATOR_NUMBER, EmulatorController.GAME.getPackageName());
		sleepTask(10_000);
		lastVerifiedStartupState = "game launch requested after it left the screen";
		return true;
	}

	/** An unreadable focus check must not trigger a relaunch, so it counts as foreground. */
	private boolean gameForegroundOrAssumed() {
		try {
			return isGameForeground();
		} catch (RuntimeException failure) {
			logDebug("Game foreground check unavailable: " + failure.getMessage());
			return true;
		}
	}

	private boolean dismissTrekHubIfPresent() {
		if (trekHubBacks >= MAX_TREK_HUB_BACKS) {
			return false;
		}
		RawImageData capture = captureStartupFrame("trek hub inspection");
		if (capture == null && usableStartupFrame(lastStartupFrame)) {
			capture = lastStartupFrame;
		}
		if (capture == null) {
			return false;
		}
		String pathOcr = "";
		try {
			pathOcr = emuManager.readText(
					EMULATOR_NUMBER,
					CommonGameAreas.STARTUP_TREK_HUB_OCR_AREA.topLeft(),
					CommonGameAreas.STARTUP_TREK_HUB_OCR_AREA.bottomRight(),
					CommonOCRSettings.STARTUP_EXIT_HINT_SETTINGS,
					true);
		} catch (IOException | OcrException | RuntimeException exception) {
			logDebug("Trek hub OCR unavailable: " + exception.getMessage());
		}
		TrekHubScreen.Evidence evidence = TrekHubScreen.inspect(capture, pathOcr);
		if (!evidence.detected()) {
			return false;
		}
		trekHubBacks++;
		lastVerifiedStartupState = "trek hub Back arrow";
		logInfo("Trek hub verified; tapping top-left Back only (no Frontier tutorial tap)"
				+ "; dismissal=" + trekHubBacks + "/" + MAX_TREK_HUB_BACKS
				+ "; ocrHint='" + (pathOcr == null ? "" : pathOcr.trim()) + "'");
		if (!tapInside(evidence.backArrow())) {
			logWarning("Trek hub Back area unavailable; no Frontier hub tap fallback.");
			return false;
		}
		lastVerifiedStartupState = "trek hub Back sent";
		return true;
	}

	private StoreRedirectEvidence inspectStoreRedirect(RawImageData capture) {
		boolean playStoreForeground = emuManager.isPackageRunning(EMULATOR_NUMBER, GOOGLE_PLAY_PACKAGE);
		return new StoreRedirectEvidence(
				isVerifiedPlayStoreRedirect(playStoreForeground, capture != null),
				playStoreForeground,
				capture != null);
	}

	static boolean isVerifiedPlayStoreRedirect(
			boolean playStoreForeground, boolean freshFrameCaptured) {
		return playStoreForeground && freshFrameCaptured;
	}

	private record StoreRedirectEvidence(boolean detected,
			boolean playStoreForeground, boolean freshFrameCaptured) {
	}

	private record MandatoryUpdateInspection(
			MandatoryUpdateScreenClassifier.Evidence evidence,
			ImageSearchResultData updateButton) {
	}

	private void deferPlayStoreRedirect(MandatoryUpdateScreenClassifier.Evidence updateEvidence,
			StoreRedirectEvidence storeRedirect) {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.PLAY_STORE_REDIRECT_COOLDOWN);
		ProfileCooldownException cooldown = playStoreRedirectCooldown(retryAt);
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_PLAY_STORE_REDIRECT);
		logError("Initialization requires operator action for profile=" + profile.getName()
				+ ", expected=update completed outside Frostguard or home/world"
				+ ", observed=Google Play foreground package"
				+ ", lastAction=tapped verified in-game Update button"
				+ ", fallback=stop-game-and-release-slot, retryAt=" + retryAt
				+ ". Technical evidence: " + updateEvidence.technicalSummary()
				+ "; foreground package " + GOOGLE_PLAY_PACKAGE + ": "
				+ storeRedirect.playStoreForeground()
				+ "; fresh post-click frame captured: " + storeRedirect.freshFrameCaptured()
				+ "; snapshot=" + snapshot.logToken()
				+ "; snapshotBasis=" + snapshot.basis() + ".");
		throw cooldown.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	static ProfileCooldownException playStoreRedirectCooldown(LocalDateTime retryAt) {
		String reason = "Google Play is waiting for the game update to be completed.";
		return new ProfileCooldownException(reason, retryAt, new ActionRequiredContext(
				"startup.play-store-redirect",
				"Complete the game update in Google Play",
				"Game update completed outside Frostguard or home/world screen",
				"Google Play foreground package after the in-game update action",
				"Tapped the detected in-game Update button, then captured a fresh frame while Google Play was foreground",
				"Stop the game, release the slot, and retry initialization after one hour"));
	}

	private void deferUnverifiedUpdatePostcondition(String reason, String technicalEvidence) {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.UPDATE_FOLLOW_UP_COOLDOWN);
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_UPDATE_FOLLOW_UP);
		logError("Initialization paused for profile=" + profile.getName()
				+ ", expected=automatic update, resource download, Play Store redirect, or home/world"
				+ ", observed=unsupported update follow-up, lastAction=tapped verified Update button"
				+ ", fallback=stop-game-and-release-slot, retryAt=" + retryAt
				+ ", reason=" + reason + " Technical evidence: " + technicalEvidence
				+ "; snapshot=" + snapshot.logToken()
				+ "; snapshotBasis=" + snapshot.basis() + ".");
		throw new ProfileCooldownException(reason, retryAt)
				.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	private enum MandatoryUpdateResult {
		NOT_PRESENT,
		COMPLETED
	}

	/**
	 * Searches for home or world screen indicators.
	 * 
	 * @return true if home or world screen is found, false otherwise
	 */
	private boolean startupStillBooting(RawImageData frame) {
		if (frame == null) {
			return false;
		}
		try {
			return StartupBootSplash.stillLoading(ImageConverter.toBufferedImage(frame));
		} catch (Throwable failure) {
			logInfo("Startup boot check failed: " + failure.getClass().getSimpleName());
			return false;
		}
	}

	private boolean searchForHomeScreen() {
		RawImageData frame = captureStartupFrame("home/world pattern inspection");
		EventDialogBlocker.detect(frame).ifPresent(kind -> {
			ProfileCooldownException blocker = EventDialogBlocker.blocker(kind, frame, profile);
			logError(blocker.getMessage() + " for profile=" + profile.getName()
					+ ", kind=" + kind.key()
					+ ", fallback=stop-game-and-release-slot, retryAt=" + blocker.getRetryAt()
					+ ", snapshot=" + (blocker.getEvidencePath().isEmpty() ? "unavailable" : blocker.getEvidencePath())
					+ ".");
			throw blocker;
		});
		ImageSearchResultData home = emuManager.locatePattern(
				EMULATOR_NUMBER, frame, TemplatesEnum.GAME_HOME_FURNACE, STARTUP_PATTERN_THRESHOLD);
		ImageSearchResultData world = emuManager.locatePattern(
				EMULATOR_NUMBER, frame, TemplatesEnum.GAME_HOME_WORLD, STARTUP_PATTERN_THRESHOLD);

		return home.isFound() || world.isFound();
	}

	/**
	 * Chooses the foreground download when a resource-pack prompt blocks startup,
	 * then waits for the game to reach the home or world screen. Pressing Enter
	 * Game would allow automation to run while required assets are still missing.
	 *
	 * @return the observed prompt/download outcome
	 */
	private ResourceDownloadResult downloadRequiredResources() {
		RawImageData frame = captureStartupFrame("resource-download prompt inspection");
		ImageSearchResultData downloadNow = emuManager.locatePattern(
				EMULATOR_NUMBER, frame, TemplatesEnum.GAME_START_DOWNLOAD_NOW, STARTUP_PATTERN_THRESHOLD);

		if (!downloadNow.isFound()) {
			return ResourceDownloadResult.NOT_PRESENT;
		}

		logInfo("Resource download prompt detected. Downloading required resources before entering the game.");
		lastVerifiedStartupState = "resource-download prompt and Download Now button";
		tapInside(downloadNow);
		lastVerifiedStartupState = "resource-download action sent";

		for (int attempt = 1; attempt <= MAX_RESOURCE_DOWNLOAD_ATTEMPTS; attempt++) {
			sleepTask(RESOURCE_DOWNLOAD_POLL_DELAY_MS);
			if (searchForHomeScreen()) {
				logInfo("Required resource download completed.");
				return ResourceDownloadResult.COMPLETED;
			}
			checkForReconnectState();
			if (dismissWelcomeBackIfPresent()) {
				logInfo("Verified Welcome back dialog dismissed after the required resource download.");
			}
			if (dismissGettingPopularIfPresent()) {
				logInfo("Verified Getting Popular dialog dismissed after the required resource download.");
			}
			if (dismissFormationConfirmationIfPresent()) {
				logInfo("Verified formation Confirmation Exit after the required resource download.");
			}
			if (dismissCloseableStartupOverlayIfPresent()) {
				logInfo("Verified closeable startup overlay dismissed after the required resource download.");
			}
			if (dismissTrekExitHintIfPresent()) {
				logInfo("Verified Trek exit hint dismissed after the required resource download.");
			}
			if (attempt % RESOURCE_DOWNLOAD_PROGRESS_LOG_INTERVAL == 0) {
				logInfo("Required resource download still in progress ("
						+ attempt * RESOURCE_DOWNLOAD_POLL_DELAY_MS / 1000 + " seconds elapsed).");
			}
		}

		logError("Required resource download did not reach the home screen within "
				+ RESOURCE_DOWNLOAD_TIMEOUT_MINUTES + " minutes.");
		return ResourceDownloadResult.TIMED_OUT;
	}

	private enum ResourceDownloadResult {
		NOT_PRESENT,
		COMPLETED,
		TIMED_OUT
	}

	private void deferResourceDownloadTimeout() {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.UNKNOWN_BLOCKER_COOLDOWN);
		String reason = "required resources did not finish before the startup timeout";
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_RESOURCE_DOWNLOAD_TIMEOUT);
		logError("Initialization blocked for profile=" + profile.getName()
				+ ", expected=resource download completed and home/world"
				+ ", observed=resource-download-timeout, lastAction=tapped verified Download Now button"
				+ ", fallback=stop-game-and-release-slot, retryAt=" + retryAt
				+ ", reason=" + reason
				+ ", snapshot=" + snapshot.logToken()
				+ ", snapshotBasis=" + snapshot.basis() + ".");
		throw new ProfileCooldownException(reason, retryAt, new ActionRequiredContext(
				"startup.resource-download-timeout",
				"Required game resources did not finish downloading",
				"Resource download completed and home/world available",
				"Resource download remained incomplete for ten minutes",
				"Tapped the verified Download Now button, then waited without further input",
				"Stop the game, release the slot, and retry initialization after fifteen minutes"))
				.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	/**
	 * Checks for the logged-in-elsewhere Tips dialog (Reconnect / Contact Us).
	 * Never taps Reconnect — that would steal the other device's session.
	 *
	 * @throws LoggedInElsewhereException when the conflict dialog is present
	 */
	private void checkForReconnectState() {
		raiseLoggedInElsewhereIfPresent();
	}

	/**
	 * OCR body text is authoritative. The Reconnect button pattern is supporting
	 * evidence when OCR is noisy.
	 */
	private void raiseLoggedInElsewhereIfPresent() {
		RawImageData frame = captureStartupFrame("logged-in-elsewhere inspection");
		String title = "";
		String body = "";
		try {
			title = emuManager.readText(
					EMULATOR_NUMBER,
					new PointData(220, 430),
					new PointData(500, 520),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
			body = emuManager.readText(
					EMULATOR_NUMBER,
					new PointData(110, 530),
					new PointData(610, 760),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
		} catch (Exception ignored) {
			// Pattern fallback below.
		}
		boolean ocrHit = LoggedInElsewhereClassifier.matches(title, body);
		ImageSearchResultData reconnect = emuManager.locatePattern(
				EMULATOR_NUMBER, frame, TemplatesEnum.GAME_HOME_RECONNECT, STARTUP_PATTERN_THRESHOLD);
		if (!ocrHit && !reconnect.isFound()) {
			return;
		}
		if (!ocrHit && reconnect.isFound()) {
			// Reconnect alone can still be this Tips dialog; require Contact Us OCR.
			String buttons = "";
			try {
				buttons = emuManager.readText(
						EMULATOR_NUMBER,
						new PointData(80, 760),
						new PointData(640, 920),
						CommonOCRSettings.BUTTON_LABEL_SETTINGS,
						true);
			} catch (Exception ignored) {
				return;
			}
			if (!LoggedInElsewhereClassifier.matchesContactUsButtons(buttons)) {
				// Legacy reconnect-only UI without Contact Us — keep old exception.
				throw new ProfileInReconnectStateException(
						"Profile " + profile.getName() + " is in a reconnect state and cannot execute the task: "
								+ taskName);
			}
		}

		LocalDateTime retryAt = LoggedInElsewherePolicy.retryAt(profile);
		boolean leaveEmulator = LoggedInElsewherePolicy.leaveEmulatorAlone();
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_LOGGED_IN_ELSEWHERE);
		lastVerifiedStartupState = "logged-in-elsewhere Tips dialog";
		logError("Account logged in elsewhere for profile=" + profile.getName()
				+ ", leaveEmulatorAlone=" + leaveEmulator
				+ ", retryAt=" + retryAt
				+ ", snapshot=" + snapshot.logToken()
				+ ", snapshotBasis=" + snapshot.basis() + ".");
		throw new LoggedInElsewhereException(
				"Account logged in on another device; leaving this session alone until " + retryAt,
				retryAt,
				leaveEmulator)
				.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	/**
	 * Handles the case where home screen was not found after all attempts.
	 * 
	 * <p>
	 * Strategy after known startup-state checks and passive waiting are exhausted:
	 * <ol>
	 * <li>Verify that Whiteout Survival owns the foreground window</li>
	 * <li>Send Android Back at most once</li>
	 * <li>Re-run only verified startup handlers while waiting for home/world</li>
	 * <li>Otherwise enter a cooldown that stops only the game and releases the slot</li>
	 * </ol>
	 */
	private boolean recoverUnknownStartupBlocker() {
		// One more dialog pass before Back/cooldown. Reuses lastStartupFrame when
		// ADB cannot refresh, which is how Welcome back was still visible in the
		// terminal initialize-blocked snapshots.
		if (dismissVerifiedStartupDialog()) {
			sleepTask(2000);
			if (searchForHomeScreen()) {
				lastVerifiedStartupState = "home/world screen after reused-frame dialog dismiss";
				logInfo("Home screen found after terminal startup-dialog recovery.");
				return true;
			}
		}

		boolean gameForeground = isGameForeground();
		if (StartupRecoveryPolicy.forUnknownBlocker(gameForeground, unknownBlockerBackAttempts)
				== StartupRecoveryPolicy.UnknownBlockerAction.TRY_GAME_BACK) {
			unknownBlockerBackAttempts++;
			lastVerifiedStartupState = "unknown startup screen with Whiteout Survival foreground";
			logWarning("Home/world remained unavailable after " + MAX_HOME_SCREEN_ATTEMPTS
					+ " passive checks. Whiteout Survival owns the foreground window; sending bounded Android Back recovery "
					+ unknownBlockerBackAttempts + "/"
					+ StartupRecoveryPolicy.MAX_UNKNOWN_BLOCKER_BACK_ATTEMPTS + ".");
			// Android Back only toggles Pause on an open cast; Exit first when present.
			if (tryExitOpenFishingMinigame()) {
				lastVerifiedStartupState = "Fishing Pause then Exit recovery sent";
				logInfo("Left an open Fishing minigame with Pause then Exit before Android Back.");
				sleepTask(1000);
				if (searchForHomeScreen()) {
					lastVerifiedStartupState = "home/world screen after Fishing minigame exit";
					logInfo("Home screen found after Fishing Pause then Exit recovery.");
					return true;
				}
			}
			pressBack();
			lastVerifiedStartupState = "bounded Android Back sent to foreground game";

			for (int attempt = 1; attempt <= MAX_UNKNOWN_BLOCKER_POSTCONDITION_ATTEMPTS; attempt++) {
				sleepTask(UNKNOWN_BLOCKER_BACK_SETTLE_MS);
				if (searchForHomeScreen()) {
					lastVerifiedStartupState = "home/world screen after bounded Android Back";
					logInfo("Home screen found after one bounded Android Back recovery.");
					return true;
				}

				checkForReconnectState();
				if (dismissWelcomeBackIfPresent()) {
					logInfo("Verified Welcome back dialog dismissed after bounded Android Back recovery.");
					continue;
				}
				if (dismissGettingPopularIfPresent()) {
					logInfo("Verified Getting Popular dialog dismissed after bounded Android Back recovery.");
					continue;
				}
				if (dismissFormationConfirmationIfPresent()) {
					logInfo("Verified formation Confirmation Exit after bounded Android Back recovery.");
					continue;
				}
				if (dismissSystemUiAnrIfPresent()) {
					logInfo("Verified System UI Close app after bounded Android Back recovery.");
					continue;
				}
				if (relaunchGameIfNotOnScreen()) {
					logInfo("Game relaunch requested after bounded Android Back recovery.");
					continue;
				}
				if (dismissTrekHubIfPresent()) {
					logInfo("Verified trek hub Back after bounded Android Back recovery.");
					continue;
				}
				if (dismissJourneyOfLightLaunchPromoIfPresent()) {
					logInfo("Verified Journey of Light launch promo after bounded Android Back recovery.");
					continue;
				}
				if (dismissArenaExpeditionScreenIfPresent()) {
					logInfo("Verified Arena of Expedition tutorial/recovery after bounded Android Back recovery.");
					continue;
				}
				if (dismissExplorationScreenIfPresent()) {
					logInfo("Verified Exploration back arrow after bounded Android Back recovery.");
					continue;
				}
				if (skipStorySceneIfPresent()) {
					logInfo("Verified story scene Skip after bounded Android Back recovery.");
					continue;
				}
				if (advanceChatSceneIfPresent()) {
					logInfo("Verified chat scene advanced after bounded Android Back recovery.");
					continue;
				}
				if (dismissCloseableStartupOverlayIfPresent()) {
					logInfo("Verified closeable startup overlay dismissed after bounded Android Back recovery.");
				}
				if (dismissTrekExitHintIfPresent()) {
					logInfo("Verified Trek exit hint dismissed after bounded Android Back recovery.");
				}
			}
		}

		deferUnknownStartupBlocker(gameForeground);
		return false;
	}

	/**
	 * Journey of Light launch promo (Mallory 2026-12-13): title + Set Forth + white X
	 * centred near (661, 266). Generic CloseCrossDetector rejects that Y (&gt; 240).
	 * Never tap Set Forth — that enters the event instead of clearing startup.
	 */
	private boolean dismissJourneyOfLightLaunchPromoIfPresent() {
		String title = "";
		String body = "";
		try {
			title = emuManager.readText(
					EMULATOR_NUMBER,
					new PointData(120, 160),
					new PointData(600, 260),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
			body = emuManager.readText(
					EMULATOR_NUMBER,
					new PointData(140, 900),
					new PointData(580, 1120),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
		} catch (Exception ignored) {
			return false;
		}
		if (!isJourneyOfLightLaunchPromoText(title, body)) {
			return false;
		}
		lastVerifiedStartupState = "Journey of Light launch promo close control";
		logInfo("Journey of Light launch promo verified; tapping the top-right close control.");
		tapInside(new PointData(644, 250), new PointData(690, 290));
		sleepTask(1000);
		return true;
	}

	static boolean isJourneyOfLightLaunchPromoText(String titleText, String bodyText) {
		String title = titleText == null ? "" : titleText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		String body = bodyText == null ? "" : bodyText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		boolean titled = title.contains("journey") && title.contains("light");
		boolean setForth = body.contains("setforth") || body.contains("expedition");
		return titled && setForth;
	}

	/**
	 * Arena of Expedition left open, including the season Def. Lineup tutorial.
	 * Skip → Def. Lineup → Skip → Save → Back; plain ranking without the hand
	 * still uses header Back only.
	 */
	private boolean dismissArenaExpeditionScreenIfPresent() {
		String header = readArenaStartupHeader();
		ArenaExpeditionStartupRecovery.Screen screen = ArenaExpeditionStartupRecovery.classifyHeader(header);
		if (screen == ArenaExpeditionStartupRecovery.Screen.NONE) {
			return false;
		}

		boolean progressed = false;
		boolean formationAlreadySaved = false;
		int backsAfterSave = 0;
		for (int step = 1; step <= ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS; step++) {
			checkPreemption();
			header = readArenaStartupHeader();
			screen = ArenaExpeditionStartupRecovery.classifyHeader(header);
			if (screen == ArenaExpeditionStartupRecovery.Screen.NONE) {
				break;
			}

			RawImageData frame = captureStartupFrame("Arena of Expedition tutorial inspection");
			if (frame == null && usableStartupFrame(lastStartupFrame)) {
				frame = lastStartupFrame;
			}
			ArenaExpeditionStartupRecovery.OverlayEvidence overlays =
					ArenaExpeditionStartupRecovery.inspectOverlays(frame);
			boolean saveLabelVisible = false;
			if (screen == ArenaExpeditionStartupRecovery.Screen.DEFENSIVE_FORMATION
					&& !formationAlreadySaved) {
				saveLabelVisible = ArenaExpeditionStartupRecovery.looksLikeSaveLabel(
						readArenaSaveLabel());
			}
			ArenaExpeditionStartupRecovery.NextAction action =
					ArenaExpeditionStartupRecovery.decideNextAction(
							screen, overlays, formationAlreadySaved);

			if (action == ArenaExpeditionStartupRecovery.NextAction.TAP_SKIP) {
				lastVerifiedStartupState = "Arena tutorial Skip";
				logInfo("Arena tutorial Skip verified; dismissing intro step " + step + "/"
						+ ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS + ".");
				if (overlays.skip() != null && overlays.skip().isFound()) {
					tapInside(overlays.skip());
				} else {
					tapInside(
							ArenaExpeditionStartupRecovery.SKIP_TOP_LEFT,
							ArenaExpeditionStartupRecovery.SKIP_BOTTOM_RIGHT);
				}
				progressed = true;
				sleepTask(1000);
				continue;
			}

			if (action == ArenaExpeditionStartupRecovery.NextAction.TAP_DEF_LINEUP) {
				lastVerifiedStartupState = "Arena Def. Lineup tutorial";
				PointData handTarget = ArenaExpeditionStartupRecovery.handTapTarget(overlays);
				if (handTarget != null) {
					logInfo("Arena Def. Lineup hand verified; tapping pointed control step " + step + "/"
							+ ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS + ".");
					tapNear(handTarget, 8);
				} else {
					logInfo("Arena Def. Lineup ROI tapped (no hand match) step " + step + "/"
							+ ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS + ".");
					tapInside(
							ArenaExpeditionStartupRecovery.DEF_LINEUP_TOP_LEFT,
							ArenaExpeditionStartupRecovery.DEF_LINEUP_BOTTOM_RIGHT);
				}
				progressed = true;
				sleepTask(1200);
				continue;
			}

			if (action == ArenaExpeditionStartupRecovery.NextAction.TAP_SAVE) {
				lastVerifiedStartupState = "Arena defensive formation Save";
				logInfo("Defensive Formation Setup verified; tapping Save step " + step + "/"
						+ ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS
						+ "; saveLabel=" + saveLabelVisible + ".");
				tapInside(
						ArenaExpeditionStartupRecovery.SAVE_TOP_LEFT,
						ArenaExpeditionStartupRecovery.SAVE_BOTTOM_RIGHT);
				formationAlreadySaved = true;
				progressed = true;
				backsAfterSave = 0;
				sleepTask(1200);
				continue;
			}

			if (action == ArenaExpeditionStartupRecovery.NextAction.TAP_BACK) {
				if (screen == ArenaExpeditionStartupRecovery.Screen.DEFENSIVE_FORMATION) {
					backsAfterSave++;
					lastVerifiedStartupState = "Arena defensive formation Back";
					logInfo("Defensive Formation Back after Save step " + step + "/"
							+ ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS + ".");
				} else {
					lastVerifiedStartupState = "Arena of Expedition header Back";
					logInfo("Arena ranking verified without tutorial overlay; tapping Back step "
							+ step + "/" + ArenaExpeditionStartupRecovery.MAX_FLOW_STEPS + ".");
				}
				tapInside(
						ArenaExpeditionStartupRecovery.BACK_TOP_LEFT,
						ArenaExpeditionStartupRecovery.BACK_BOTTOM_RIGHT);
				progressed = true;
				sleepTask(1000);
				if (screen == ArenaExpeditionStartupRecovery.Screen.ARENA_OF_EXPEDITION
						|| backsAfterSave >= 2) {
					break;
				}
				continue;
			}
			break;
		}
		return progressed;
	}

	private String readArenaStartupHeader() {
		try {
			return emuManager.readText(
					EMULATOR_NUMBER,
					ArenaExpeditionStartupRecovery.HEADER_TOP_LEFT,
					ArenaExpeditionStartupRecovery.HEADER_BOTTOM_RIGHT,
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
		} catch (Exception ignored) {
			return "";
		}
	}

	private String readArenaSaveLabel() {
		try {
			return emuManager.readText(
					EMULATOR_NUMBER,
					ArenaExpeditionStartupRecovery.SAVE_LABEL_TOP_LEFT,
					ArenaExpeditionStartupRecovery.SAVE_LABEL_BOTTOM_RIGHT,
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
		} catch (Exception ignored) {
			return "";
		}
	}

	static boolean isArenaExpeditionHeaderText(String headerText) {
		return ArenaExpeditionStartupRecovery.isArenaExpeditionHeaderText(headerText);
	}

	static boolean isDefensiveFormationHeaderText(String headerText) {
		return ArenaExpeditionStartupRecovery.isDefensiveFormationHeaderText(headerText);
	}

	private boolean dismissExplorationScreenIfPresent() {
		String header = "";
		try {
			header = emuManager.readText(
					EMULATOR_NUMBER,
					new PointData(90, 15),
					new PointData(340, 75),
					CommonOCRSettings.BUTTON_LABEL_SETTINGS,
					true);
		} catch (Exception ignored) {
			return false;
		}
		if (!isExplorationHeaderText(header)) {
			return false;
		}
		logInfo("Detected Exploration screen during startup recovery (header='" + header.trim()
				+ "'); tapping top-left back arrow.");
		tapInside(new PointData(30, 20), new PointData(72, 60));
		sleepTask(1000);
		return true;
	}

	static boolean isExplorationHeaderText(String headerText) {
		if (headerText == null || headerText.isBlank()) {
			return false;
		}
		String normalized = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
		return normalized.contains("exploration");
	}

	private boolean isGameForeground() {
		return emuManager.isPackageRunning(EMULATOR_NUMBER, EmulatorController.GAME.getPackageName());
	}

	private void deferUnknownStartupBlocker(boolean gameForeground) {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.UNKNOWN_BLOCKER_COOLDOWN);
		String reason = "home/world remained unavailable after bounded in-game recovery";
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_INITIALIZE_BLOCKED);
		logError("Initialization blocked for profile=" + profile.getName()
				+ ", expected=home/world, observed=unknown-startup-blocker"
				+ ", gameForeground=" + gameForeground
				+ ", lastAction=" + (unknownBlockerBackAttempts > 0 ? "bounded-android-back" : "none")
				+ ", recoveryAttempts=" + unknownBlockerBackAttempts
				+ "/" + StartupRecoveryPolicy.MAX_UNKNOWN_BLOCKER_BACK_ATTEMPTS
				+ ", fallback=stop-game-and-release-slot, retryAt=" + retryAt
				+ ", reason=" + reason
				+ ", snapshot=" + snapshot.logToken()
				+ ", snapshotBasis=" + snapshot.basis() + ".");
		throw new ProfileCooldownException(reason, retryAt, new ActionRequiredContext(
				"startup.home-unavailable-after-game-back",
				"Startup remains blocked after automatic recovery",
				"home/world",
				"unsupported startup screen",
				gameForeground
						? "One bounded Android Back sent only while Whiteout Survival owned the foreground window"
						: "No input sent because Whiteout Survival did not own the foreground window",
				"Stop the game, release the slot, and retry initialization after fifteen minutes"))
				.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	private boolean tryExitOpenFishingMinigame() {
		return FishingMinigameExit.tryExit(new FishingMinigameExit.Host() {
			@Override
			public ImageSearchResultData locate(TemplatesEnum template, AreaData area) {
				return emuManager.locatePattern(
						EMULATOR_NUMBER,
						template,
						area.topLeft(),
						area.bottomRight(),
						90);
			}

			@Override
			public void tap(ImageSearchResultData hit) {
				tapInside(hit);
			}

			@Override
			public void waitMillis(long millis) {
				sleepTask(millis);
			}
		});
	}

	/**
	 * Saves the last decision frame before the queue stops the game.
	 * A missing frame gets one fresh capture, marked best-effort. Failure
	 * does not replace the cooldown.
	 */
	private StartupBlockerSnapshots.Retention retainTerminalSnapshot(String type) {
		StartupBlockerSnapshots.Retention retention = StartupBlockerSnapshots.retain(
				startupSnapshots,
				lastStartupFrame,
				() -> captureStartupFrame("terminal startup snapshot"),
				type,
				Instant.now(),
				profile);
		if (!retention.saved()) {
			logWarning("Startup snapshot was not saved; cooldown continues without screen evidence.");
		}
		return retention;
	}

	/**
	 * Verifies and switches character if needed.
	 * 
	 * <p>
	 * This method:
	 * <ol>
	 * <li>Verifies current character matches profile configuration</li>
	 * <li>If character doesn't match, switches to correct character</li>
	 * <li>If character matches or config not set, continues normally</li>
	 * </ol>
	 * 
	 * <p>
	 * If character switching fails (character not found), the emulator is closed
	 * and the method returns false. The queue will continue to the next profile.
	 * 
	 * <p>
	 * If character switch is successful, waits for game to reload and re-checks
	 * home screen before returning true.
	 * 
	 * @return true if character verification/switching succeeded, false if failed
	 */
	private boolean verifyAndSwitchCharacter() {
		// Check if character configuration is set
		String characterName = profile.getCharacterName();
		String characterId = profile.getCharacterId();
		
		// If no character info is configured, skip verification
		if ((characterName == null || characterName.isEmpty()) &&
			(characterId == null || characterId.isEmpty())) {
			logInfo("No character configuration found. Skipping character verification.");
			return true; // Continue with initialization
		}

		CharacterSignIn.Outcome outcome = CharacterSignIn.run(new CharacterSignIn.Steps() {
			@Override
			public CharacterSignIn.Check check() {
				return checkActiveCharacter();
			}

			@Override
			public CharacterSignIn.Switch switchCharacter() {
				return switchToConfiguredCharacter();
			}
		}, StartupRecoveryPolicy.MAX_CHARACTER_SWITCHES);
		switch (outcome) {
			case CONFIRMED -> {
				return true;
			}
			case UNREADABLE -> deferCharacterVerifyFailure();
			case NOT_FOUND -> deferCharacterNotFound();
			case HOME_NOT_READY -> logInfo("Home screen was not reached during the character check.");
		}
		return false;
	}

	private CharacterSignIn.Check checkActiveCharacter() {
		for (int attempt = 1; attempt <= StartupRecoveryPolicy.CHARACTER_VERIFY_ATTEMPTS; attempt++) {
			dismissTransientStartupDialogs();
			if (!searchForHomeScreen()) {
				// Welcome back can cover home after it was already found. The wait
				// below dismisses that dialog. A warning here would pause before Confirm.
				logInfo("Home screen not visible before character verify attempt "
						+ attempt + "/" + StartupRecoveryPolicy.CHARACTER_VERIFY_ATTEMPTS
						+ ". Checking startup dialogs before retrying.");
				if (!waitForHomeScreen()) {
					return CharacterSignIn.Check.HOME_NOT_READY;
				}
			}

			if (characterSwitchHelper.verifyCurrentCharacter(profile)) {
				logInfo("Character verification passed - correct character is active.");
				return CharacterSignIn.Check.MATCH;
			}

			if (!characterSwitchHelper.lastVerifyUnreadable()) {
				return CharacterSignIn.Check.MISMATCH;
			}

			logWarning("Character verify attempt " + attempt + "/"
					+ StartupRecoveryPolicy.CHARACTER_VERIFY_ATTEMPTS
					+ " could not read Chief Profile; recovering overlays before retry.");
			dismissTransientStartupDialogs();
			if (characterSwitchHelper.lastAvatarTapsIgnored()) {
				followForcedGuide();
			}
		}
		return CharacterSignIn.Check.UNREADABLE;
	}

	/**
	 * A forced guide stays up across launches and character changes, so an unfollowed one blocks
	 * every profile that shares the login.
	 */
	private void followForcedGuide() {
		ForcedGuideRecovery.Result result = ForcedGuideRecovery.run(new ForcedGuideRecovery.Screen() {
			@Override
			public RawImageData capture() {
				return captureStartupFrame("forced guide inspection");
			}

			@Override
			public boolean homeVisible() {
				return searchForHomeScreen();
			}

			@Override
			public boolean advanceScene() {
				return skipStorySceneIfPresent() || advanceChatSceneIfPresent();
			}

			@Override
			public void tap(GuideHand hand, RawImageData frame) {
				String snapshot = startupSnapshots.write(frame, StartupBlockerSnapshots.ACTIVITY_GUIDE, profile,
						StartupBlockerSnapshots.TYPE_GUIDE_STEP, Instant.now()).orElse("unavailable");
				lastVerifiedStartupState = "forced guide step";
				logInfo("Forced guide: tapping " + hand.target() + " under the pointing hand; handScore="
						+ String.format(java.util.Locale.ROOT, "%.1f", hand.score()) + "%; snapshot=" + snapshot + ".");
				tapInside(hand.target());
			}

			@Override
			public void back() {
				logInfo("Forced guide: no hand left on this page; pressing Back.");
				pressBack();
			}

			@Override
			public void settle() {
				sleepTask(GUIDE_STEP_SETTLE_MS);
			}
		});
		String summary = "Forced guide check after ignored avatar taps: outcome=" + result.outcome()
				+ "; taps=" + result.taps() + "; backs=" + result.backs() + ".";
		if (result.outcome() == ForcedGuideRecovery.Outcome.PAID_STEP
				|| result.outcome() == ForcedGuideRecovery.Outcome.STUCK) {
			logRetryableWarning(summary + " The guide needs a look by the operator.");
		} else {
			logInfo(summary);
		}
	}

	private CharacterSignIn.Switch switchToConfiguredCharacter() {
		logInfo("Current character does not match profile configuration. Switching character...");

		if (!characterSwitchHelper.switchToCharacter(profile)) {
			return CharacterSignIn.Switch.NOT_FOUND;
		}
		if (!characterSwitchHelper.lastSwitchRequiredReload()) {
			logInfo("Target character was already active; confirmed from roster/Chief Profile.");
			return CharacterSignIn.Switch.CONFIRMED;
		}

		logInfo("Character switch successful. Waiting for game to reload...");
		sleepTask(CharacterSwitchHelper.CHARACTER_SWITCH_RELOAD_DELAY_MS);
		if (!waitForHomeScreen()) {
			return CharacterSignIn.Switch.HOME_NOT_READY;
		}
		logInfo("Home screen verified after character switch.");
		// Without an ID the roster name is the only evidence, and it already matched.
		return profile.getCharacterId() == null || profile.getCharacterId().isBlank()
				? CharacterSignIn.Switch.CONFIRMED
				: CharacterSignIn.Switch.NEEDS_CHECK;
	}

	/** Ends the visit: a plain return would let the profile's tasks run on another character. */
	private void deferCharacterNotFound() {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.CHARACTER_NOT_FOUND_COOLDOWN);
		logError("The configured character was not found for profile=" + profile.getName()
				+ "; yielding emulator slot until " + retryAt + ".");
		throw new ProfileCooldownException(
				"Configured character not found among the login's characters",
				retryAt,
				new ActionRequiredContext(
						"startup.character-not-found",
						"The configured character could not be signed in",
						"Chief Profile showing the configured character ID",
						"another character, or no matching row in the character list",
						"Character list scanned; every switch was checked by ID",
						"Check the character name, ID and state in the profile; Frostguard retries after 15 minutes"));
	}

	/**
	 * One pass of known startup dialogs that can sit on home and swallow the
	 * avatar tap used for character verification.
	 */
	private void dismissTransientStartupDialogs() {
		if (dismissWelcomeBackIfPresent()) {
			logInfo("Dismissed Welcome back before character verification.");
			sleepTask(1000);
		}
		if (dismissGettingPopularIfPresent()) {
			logInfo("Dismissed Getting Popular before character verification.");
			sleepTask(1000);
		}
		if (dismissFormationConfirmationIfPresent()) {
			logInfo("Dismissed formation Confirmation before character verification.");
			sleepTask(1000);
		}
		if (dismissCloseableStartupOverlayIfPresent()) {
			logInfo("Dismissed closeable startup overlay before character verification.");
			sleepTask(1000);
		}
		if (dismissTrekExitHintIfPresent()) {
			logInfo("Dismissed Trek exit hint before character verification.");
			sleepTask(1000);
		}
	}

	private void deferCharacterVerifyFailure() {
		LocalDateTime retryAt = LocalDateTime.now().plus(StartupRecoveryPolicy.CHARACTER_VERIFY_COOLDOWN);
		StartupBlockerSnapshots.Retention snapshot = retainTerminalSnapshot(
				StartupBlockerSnapshots.TYPE_INITIALIZE_BLOCKED);
		logError("Character verification blocked on Chief Profile for profile=" + profile.getName()
				+ "; yielding emulator slot until " + retryAt
				+ "; snapshot=" + snapshot.logToken()
				+ "; snapshotBasis=" + snapshot.basis() + ".");
		throw new ProfileCooldownException(
				"Chief Profile character check blocked by overlay or unreadable OCR",
				retryAt,
				new ActionRequiredContext(
						"startup.character-verify-blocked",
						"Character verification could not open or read Chief Profile",
						"Chief Profile with readable name/ID",
						"overlay or unreadable Chief Profile",
						"Avatar tap / Settings wait / OCR retries exhausted",
						"Dismiss leftover dialogs if still visible; Frostguard retries after five minutes"))
				.withEvidencePath(snapshot.saved() ? snapshot.relativePath() : "");
	}

	/**
	 * Handles successful initialization.
	 * 
	 * <p>
	 * Reads the current stamina value from the profile screen and stores it
	 * in the StaminaService for use by other tasks.
	 * 
	 * <p>
	 * After this method completes, the task ends without rescheduling
	 * (recurring=false is already set at the start of execute()).
	 */
	private void handleInitializationSuccess() {
		logInfo("Initialization successful. Reading initial stamina value.");
		staminaHelper.updateStaminaFromHud();
		logInfo("Initialization task completed successfully.");
	}

	/**
	 * Specifies that this task can start from any screen location.
	 * Since this is the first task, the screen state is unknown.
	 * 
	 * @return LaunchPoint.ANY
	 */
	@Override
	protected LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.ANY;
	}

	/**
	 * Indicates that this task does not provide daily mission progress.
	 * 
	 * @return false
	 */
	@Override
	public boolean provideDailyMissionProgress() {
		return false;
	}
}
