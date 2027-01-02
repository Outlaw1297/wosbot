package dev.frostguard.tasks.pets;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.List;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;

public class LifeEssenceCaringRoutine extends DelayedTask {

	// ===================== CONSTANTS =====================
	// Navigation coordinates
	private static final PointData CARING_TAB_BUTTON = new PointData(670, 100);
	private static final PointData BACK_TO_MAP_BUTTON = new PointData(42, 28);

	private static final int ESSENCE_MARKER_MATCH_PX = 40;

	// Retry limits
	private static final int MAX_ISLAND_SCROLL_ATTEMPTS = 10;
	private static final int MAX_CARING_BUTTON_SEARCHES = 3;

	// Default configuration values
	private static final int DEFAULT_RETRY_OFFSET_MINUTES = Integer.parseInt(
			ConfigurationKeyEnum.ALLIANCE_LIFE_ESSENCE_OFFSET_INT.getDefaultValue());

	// Configuration (loaded fresh each execution)
	private int retryOffsetMinutes;

	public LifeEssenceCaringRoutine(AccountDescriptor profile, TpDailyTaskEnum dailyMission) {
		super(profile, dailyMission);
	}

	@Override
	protected void execute() {

		// Load configuration
		loadConfiguration();

		// Navigate to Life Essence menu. null means the absent-row park already ran.
		Boolean reached = navigateToLifeEssenceMenu();
		if (reached == null) {
			return;
		}
		if (!reached) {
			logWarning("Failed to navigate to Life Essence menu. Retrying in " + retryOffsetMinutes + " minutes.");
			reschedule(LocalDateTime.now().plusMinutes(retryOffsetMinutes));
			return;
		}

		claimCurrentIslandEssence();

		int islandsCared = 0;
		for (int i = 0; i < 4; i++) {
			// Check if daily attempts are available
			if (!checkDailyAttemptsAvailable()) {
				closeAllMenus();
				reschedule(GameTimeUtils.dailyResetTime());
				return;
			}

			// Attempt to find and care for an island
			if (findAndCareForIsland()) {
				islandsCared++;
				logInfo("Life Essence caring completed successfully for " + islandsCared + " islands.");
				if (islandsCared >= 3) {
					logInfo("Life Essence caring completed successfully for all islands today. Rescheduling for next game reset.");
					closeAllMenus();
					reschedule(GameTimeUtils.dailyResetTime());
					return;
				}
			}
		}

		// No island found - retry later

		closeAllMenus();
		reschedule(LocalDateTime.now().plusMinutes(retryOffsetMinutes));
	}

	/**
	 * Load configuration from profile after refresh
	 */
	private void loadConfiguration() {
		Integer configOffset = profile.getConfig(
				ConfigurationKeyEnum.ALLIANCE_LIFE_ESSENCE_OFFSET_INT,
				Integer.class);

		this.retryOffsetMinutes = (configOffset != null && configOffset > 0)
				? configOffset
				: DEFAULT_RETRY_OFFSET_MINUTES;

		logDebug("Configuration loaded: retryOffsetMinutes=" + retryOffsetMinutes);
	}

	/**
	 * Navigate to the Life Essence menu
	 * 
	 * Navigation flow:
	 * Uses the shared sidebar navigator to select Daily, locate the Life Essence row,
	 * and tap the Go control associated with that detected row. A genuine absent row
	 * parks for six hours instead of the short caring retry offset.
	 * 
	 * @return {@code true} when the island opened, {@code false} for a transient open
	 *         failure, or {@code null} when the absent-row park already rescheduled
	 */
	private Boolean navigateToLifeEssenceMenu() {
		logInfo("Navigating to Life Essence menu");
		SidebarRowLookup row = navigationHelper.findSidebarDestinationRowWithStatus(
				SidebarDestination.LIFE_ESSENCE);
		if (row.status() == SidebarRowLookup.Status.DESTINATION_ABSENT) {
			LocalDateTime retryAt = LifeEssenceSchedule.absentRowPark(LocalDateTime.now());
			String snapshot = TaskDiagnosticSnapshots.capture(
					emuManager, EMULATOR_NUMBER, "lifeessencecaring", "row-absent", profile);
			logInfo("Life Essence row is absent from the Daily sidebar. Next check at "
					+ retryAt
					+ (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
			reschedule(retryAt);
			navigationHelper.closeSidebar();
			return null;
		}
		return navigationHelper.navigateToSidebarDestination(SidebarDestination.LIFE_ESSENCE);
	}

	/**
	 * Check if daily caring attempts are available
	 * 
	 * UI Navigation:
	 * 1. Open the Caring tab (top-right icon)
	 * 2. Search for "Daily Caring Available" indicator
	 * 
	 * @return true if attempts available, false if exhausted
	 */
	private boolean checkDailyAttemptsAvailable() {
		logInfo("Checking for daily caring attempts");

		// Open the Caring tab (alliance caring list)
		logDebug("Opening Caring tab");
		tapNear(CARING_TAB_BUTTON);
		sleepTask(2000);

		// Search for daily attempt indicator
		ImageSearchResultData dailyAttemptIndicator = templateSearchHelper.locatePattern(
				TemplatesEnum.LIFE_ESSENCE_DAILY_CARING_AVAILABLE,
				SearchConfig.builder().build());

		if (dailyAttemptIndicator.isFound()) {
			logInfo("Daily caring attempt is available");
			return true;
		}

		logInfo("No daily caring attempts remaining. Rescheduling for next game reset.");
		return false;
	}

	/**
	 * Search through the alliance island list to find one that needs caring
	 * 
	 * Strategy:
	 * 1. Scroll through island list (up to MAX_ISLAND_SCROLL_ATTEMPTS times)
	 * 2. Look for "Go to Island" button on each screen
	 * 3. If found, navigate to island and perform caring
	 * 
	 * @return true if island found and cared for, false if none found
	 */
	private boolean findAndCareForIsland() {
		logInfo("Searching for island that needs caring");

		boolean rankingMoved = false;
		for (int scrollAttempt = 0; scrollAttempt < MAX_ISLAND_SCROLL_ATTEMPTS; scrollAttempt++) {
			logDebug("Searching islands on screen (scroll attempt " + (scrollAttempt + 1) +
					"/" + MAX_ISLAND_SCROLL_ATTEMPTS + ")");

			// Search for "Go to Island" button indicating island needs care
			ImageSearchResultData gotoIslandButton = templateSearchHelper.locatePattern(
					TemplatesEnum.LIFE_ESSENCE_DAILY_CARING_GOTO_ISLAND,
					SearchConfig.builder().build());

			if (gotoIslandButton.isFound()) {
				logInfo("Found island needing care (after " + (scrollAttempt + 1) + " scroll(s))");
				return performCaringOnIsland(gotoIslandButton);
			}

			// Not found on this screen - scroll the ranking, above the pinned self row.
			if (scrollAttempt < MAX_ISLAND_SCROLL_ATTEMPTS - 1) {
				logDebug("No island found on this screen. Scrolling to see more islands.");
				if (!scrollRanking(rankingMoved)) {
					break;
				}
				rankingMoved = true;
			}
		}

		logInfo("No island needing care found after " + MAX_ISLAND_SCROLL_ATTEMPTS + " scroll attempts");
		return false;
	}

	/**
	 * Navigate to an island and perform the caring action
	 * 
	 * Process:
	 * 1. Click "Go to Island" button to navigate to island on map
	 * 2. Wait for map navigation to complete
	 * 3. Search for "Caring" button on the island
	 * 4. Click caring button to complete the action
	 * 5. Return to world map
	 * 
	 * @param gotoButton The button to navigate to the island
	 * @return true if caring performed successfully, false if button not found
	 */
	private boolean performCaringOnIsland(ImageSearchResultData gotoButton) {
		logInfo("Navigating to island location");

		// Click "Go to Island" to navigate on world map
		tapInside(gotoButton);
		sleepTask(5000);

		// Search for the caring button multiple times
		// (May take a moment for island UI to fully load after navigation)
		for (int attempt = 0; attempt < MAX_CARING_BUTTON_SEARCHES; attempt++) {
			logDebug("Searching for caring button (attempt " + (attempt + 1) +
					"/" + MAX_CARING_BUTTON_SEARCHES + ")");

			ImageSearchResultData caringButton = templateSearchHelper.locatePattern(
					TemplatesEnum.LIFE_ESSENCE_DAILY_CARING_BUTTON_CURRENT,
					SearchConfig.builder().build());
			if (!caringButton.isFound()) {
				caringButton = templateSearchHelper.locatePattern(
						TemplatesEnum.LIFE_ESSENCE_DAILY_CARING_BUTTON,
						SearchConfig.builder().build());
			}

			if (caringButton.isFound()) {
				logInfo("Caring button found. Performing caring action.");

				// Click the caring button
				tapInside(caringButton);
				sleepTask(5000);

				// Go back to our island view we're back on main map
				tapNear(BACK_TO_MAP_BUTTON);
				sleepTask(3000);

				logInfo("Caring action completed successfully");
				return true;
			}

			// Not found yet - wait a bit longer for UI to load
			if (attempt < MAX_CARING_BUTTON_SEARCHES - 1) {
				sleepTask(1000);
			}
		}

		logWarning("Caring button not found after " + MAX_CARING_BUTTON_SEARCHES +
				" attempts. Island may not need care or UI didn't load properly.");

		// Return to world map even if caring failed
		tapNear(BACK_TO_MAP_BUTTON);
		sleepTask(1000);

		return false;
	}

	/**
	 * Collects the leaf on the island that is already open. Alliance caring
	 * opens that island first; the leaf is the current account's essence.
	 * A tap counts only when the marker is gone on the next capture.
	 */
	private void claimCurrentIslandEssence() {
		logInfo("Checking the current island for Life Essence");
		int confirmed = 0;
		for (int attempt = 0; attempt < 3; attempt++) {
			List<PointData> markers = readEssenceMarkers();
			if (markers == null) {
				logRetryableWarning("Current island essence could not be read. Continuing to alliance islands.");
				return;
			}
			if (markers.isEmpty()) {
				logInfo(confirmed == 0
						? "No Life Essence marker on the current island"
						: "Collected " + confirmed + " Life Essence marker(s) from the current island");
				return;
			}
			PointData tap = markers.get(0);
			logInfo("Tapping the current island Life Essence marker at " + tap);
			tapNear(tap);
			sleepTask(500);
			List<PointData> after = readEssenceMarkers();
			if (after == null) {
				logRetryableWarning("Current island essence tap was not confirmed. Continuing to alliance islands.");
				return;
			}
			if (markerStillPresent(after, tap)) {
				logRetryableWarning("Life Essence marker is still present after the tap at " + tap
						+ ". Continuing to alliance islands.");
				return;
			}
			confirmed++;
		}
		logInfo("Collected " + confirmed + " Life Essence marker(s) from the current island");
	}

	private List<PointData> readEssenceMarkers() {
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			BufferedImage image = ImageConverter.toBufferedImage(frame);
			if (image == null) {
				return null;
			}
			return LifeEssenceMarkerDetector.locate(image);
		} catch (Exception ex) {
			TaskControlSignals.rethrowControlSignal(ex);
			logDebug("Life Essence capture failed: " + ex.getClass().getSimpleName()
					+ ": " + ex.getMessage());
			return null;
		}
	}

	private static boolean markerStillPresent(List<PointData> markers, PointData tap) {
		for (PointData marker : markers) {
			if (Math.abs(marker.getX() - tap.getX()) <= ESSENCE_MARKER_MATCH_PX
					&& Math.abs(marker.getY() - tap.getY()) <= ESSENCE_MARKER_MATCH_PX) {
				return true;
			}
		}
		return false;
	}

	/**
	 * Drags the ranking through the chief rows. The pinned self row at the
	 * bottom does not scroll the list, so a stroke that leaves the sampled
	 * rows unchanged is retried once higher up and then the search stops.
	 */
	private boolean scrollRanking(boolean alreadyMoved) {
		BufferedImage before = captureRanking();
		swipe(IslandRankingScroll.START, IslandRankingScroll.END, IslandRankingScroll.DURATION_MS);
		sleepTask(800);
		BufferedImage after = captureRanking();
		if (IslandRankingScroll.moved(before, after)) {
			return true;
		}
		logDebug("Ranking list did not move. Retrying the scroll from a higher row.");
		swipe(IslandRankingScroll.RETRY_START, IslandRankingScroll.RETRY_END, IslandRankingScroll.DURATION_MS);
		sleepTask(800);
		BufferedImage retried = captureRanking();
		if (IslandRankingScroll.moved(after, retried)) {
			return true;
		}
		if (alreadyMoved) {
			logInfo("Island ranking is at the end of the list.");
			return false;
		}
		logRetryableWarning("Island ranking did not scroll. "
				+ TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "lifeessence", "ranking-scroll", profile));
		return false;
	}

	private BufferedImage captureRanking() {
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			return ImageConverter.toBufferedImage(frame);
		} catch (Exception ex) {
			TaskControlSignals.rethrowControlSignal(ex);
			return null;
		}
	}

	/**
	 * Close all menus and return to world map
	 * 
	 * Uses multiple taps of the back-to-map button to ensure
	 * all overlays and menus are closed
	 */
	private void closeAllMenus() {
		logDebug("Closing all menus and returning to world map");
		sleepTask(300);
		tapInside(BACK_TO_MAP_BUTTON, BACK_TO_MAP_BUTTON, 2, 1000);
	}

	@Override
	protected LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.ANY;
	}

}
