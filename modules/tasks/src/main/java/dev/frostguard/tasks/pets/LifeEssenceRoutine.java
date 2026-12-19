package dev.frostguard.tasks.pets;

import java.awt.image.BufferedImage;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;

public class LifeEssenceRoutine extends DelayedTask {

	// ===================== CONSTANTS =====================
	// Navigation coordinates
	private static final PointData SHOP_TAB_BUTTON = new PointData(670, 195);
	private static final PointData EXIT_BUTTON = new PointData(40, 30);
	/**
	 * Marketplace "Refreshes In: Nd HH:MM:SS" banner. Since the Mark of Revival Shop
	 * sub-tab row (y 229-248) arrived, the banner text sits at y 303-322; the single-line
	 * OCR band must exclude that sub-tab label and the tiles that start near y 360.
	 */
	static final AreaData MARKETPLACE_REFRESH_AREA = new AreaData(
			new PointData(120, 290),
			new PointData(600, 340));

	// Default configuration values
	private static final int DEFAULT_OFFSET_MINUTES = Integer.parseInt(
			ConfigurationKeyEnum.LIFE_ESSENCE_OFFSET_INT.getDefaultValue());
	// Configuration (loaded fresh each execution)
	private int offsetMinutes;
	private boolean buyWeeklyScroll;

	// Persisted retry state loaded at the start of each execution
	private int consecutiveFailures = 0;

	public LifeEssenceRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
		super(profile, tpDailyTask);
	}

	@Override
	protected void execute() {

		// Load configuration
		loadConfiguration();

		loadFailureState();

		// Navigate to Life Essence menu. null means the absent-row park already ran.
		Boolean reached = navigateToLifeEssenceMenu();
		if (reached == null) {
			return;
		}
		if (!reached) {
			handleNavigationFailure();
			return;
		}

		if (!waitForIslandScene()) {
			scheduleRetry("Life Essence island did not finish loading");
			return;
		}

		// Claim available Life Essence
		ClaimRun claim = claimLifeEssence();
		if (!claim.cleanFinish()) {
			handleClaimFailure(claim.confirmedClaims());
			return;
		}

		boolean weeklyScrollUnresolved = buyWeeklyScroll && shouldBuyWeeklyScroll() && !buyWeeklyFreeScroll();
		if (!countsAsCompletedRun(weeklyScrollUnresolved)) {
			scheduleRetry("Weekly scroll outcome is unknown");
			return;
		}

		likeIsland();

		exitAndReschedule(claim.confirmedClaims());
	}

	private void likeIsland() {

		ImageSearchResultData likeButton = templateSearchHelper.locatePattern(
				TemplatesEnum.ISLAND_LIKE_BUTTON,
				SearchConfig.builder()
						.withArea(new AreaData(new PointData(634, 718), new PointData(700, 774)))
						.withThreshold(95)
						.withMaxAttempts(3)
						.withDelay(100)
						.build());
		if (likeButton.isFound()) {
			logInfo("Liking the island");
			tapInside(likeButton);
			sleepTask(500); // Wait for like action
		}
	}

	/**
	 * Load configuration from profile after refresh
	 */
	private void loadConfiguration() {
		Integer configOffset = profile.getConfig(
				ConfigurationKeyEnum.LIFE_ESSENCE_OFFSET_INT,
				Integer.class);

		this.offsetMinutes = (configOffset != null && configOffset > 0)
				? configOffset
				: DEFAULT_OFFSET_MINUTES;

		this.buyWeeklyScroll = profile.getConfig(
				ConfigurationKeyEnum.LIFE_ESSENCE_BUY_WEEKLY_SCROLL_BOOL,
				Boolean.class);

		logDebug("Configuration loaded: offsetMinutes=" + offsetMinutes +
				", buyWeeklyScroll=" + buyWeeklyScroll);
	}

	private void loadFailureState() {
		Integer failures = profile.getConfig(
				ConfigurationKeyEnum.LIFE_ESSENCE_CONSECUTIVE_FAILURES_INT,
				Integer.class);
		consecutiveFailures = failures == null ? 0 : Math.max(0, failures);
	}

	/**
	 * Navigate to the Life Essence menu
	 * 
	 * Navigation flow:
	 * Uses the shared sidebar navigator to select Daily, locate the Life Essence row,
	 * and tap the Go control associated with that detected row. A genuine absent row
	 * parks for six hours instead of climbing the short capture-retry ladder.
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
					emuManager, EMULATOR_NUMBER, "lifeessence", "row-absent", profile);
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
	 * The sidebar settle returns while My Island is still opening. Marker reads
	 * before the header is up look empty and must not be recorded as a collection.
	 */
	private boolean waitForIslandScene() {
		logInfo("Waiting for the Life Essence island to finish loading");
		for (int attempt = 1; attempt <= 8; attempt++) {
			if (islandHeaderVisible()) {
				logInfo("Life Essence island is on screen");
				// The top HUD header appears before the 3D island buildings and floating
				// Life Essence bubbles finish loading; wait for the scene to settle.
				sleepTask(3500);
				return true;
			}
			sleepTask(700);
		}
		return false;
	}

	private boolean islandHeaderVisible() {
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			return LifeEssenceIsland.headerVisible(ImageConverter.toBufferedImage(frame));
		} catch (RuntimeException ex) {
			return false;
		}
	}

	/**
	 * Claim visible Life Essence markers.
	 *
	 * A confirmed claim is a marker that disappears on the next capture.
	 * Two valid empty captures finish the run, including an island that was
	 * already collected. A capture failure stops the run so it can be retried.
	 */
	private ClaimRun claimLifeEssence() {
		logInfo("Searching for claimable Life Essence");
		LifeEssenceClaimPolicy.State state = LifeEssenceClaimPolicy.State.initial();
		while (true) {
			LifeEssenceClaimPolicy.Step step = LifeEssenceClaimPolicy.advance(state, observeClaimMarkers());
			state = step.next();
			logDebug("Claim capture " + state.captures() + "/" + LifeEssenceClaimPolicy.MAX_CAPTURES
					+ " outcome=" + step.outcome()
					+ " confirmed=" + step.confirmedClaims()
					+ " reason=" + step.reason());
			switch (step.outcome()) {
				case TAP -> {
					logInfo("Tapping Life Essence marker at " + step.tap());
					tapNear(step.tap());
					sleepTask(500);
				}
				case WAIT -> sleepTask(1500);
				case FINISH -> {
					logInfo("Claimed " + step.confirmedClaims() + " Life Essence items");
					return new ClaimRun(true, step.confirmedClaims());
				}
				case RETRY -> {
					logWarning("Life Essence claim stopped: " + step.reason()
							+ ". Confirmed claims: " + step.confirmedClaims());
					return new ClaimRun(false, step.confirmedClaims());
				}
			}
		}
	}

	private LifeEssenceClaimPolicy.Observation observeClaimMarkers() {
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			BufferedImage image = ImageConverter.toBufferedImage(frame);
			return LifeEssenceClaimPolicy.Observation.markers(
					LifeEssenceSearchKind.COLOR.open(null).find(image));
		} catch (Exception ex) {
			logWarning("Life Essence capture failed: " + ex.getClass().getSimpleName()
					+ ": " + ex.getMessage());
			return LifeEssenceClaimPolicy.Observation.failed();
		}
	}

	/**
	 * Check if weekly free scroll should be purchased
	 * 
	 * Checks profile config for next allowed purchase time.
	 * If not set or time has passed, returns true.
	 */
	private boolean shouldBuyWeeklyScroll() {
		String nextScrollTimeStr = profile.getConfig(
				ConfigurationKeyEnum.LIFE_ESSENCE_NEXT_SCROLL_TIME_STRING,
				String.class);

		if (nextScrollTimeStr == null || nextScrollTimeStr.isEmpty()) {
			logDebug("No scroll cooldown set. Attempting to buy.");
			return true;
		}

		try {
			LocalDateTime nextScrollTime = LocalDateTime.parse(nextScrollTimeStr);

			if (LocalDateTime.now().isAfter(nextScrollTime)) {
				logDebug("Scroll cooldown expired. Attempting to buy.");
				return true;
			}

			logInfo("Weekly scroll not yet available. Next purchase at: " +
					nextScrollTime);
			return false;

		} catch (Exception e) {
			logWarning("Failed to parse next scroll time: " + e.getMessage());
			return true; // Try anyway if parse fails
		}
	}

	/**
	 * Attempt to purchase the weekly free scroll
	 * 
	 * Process:
	 * 1. Navigate to shop tab
	 * 2. Select the Life Essence Shop sub-tab
	 * 3. Search for weekly free scroll offer
	 * 4. Click scroll to open purchase dialog
	 * 5. Click buy button to confirm
	 * 6. Update next available time to next Monday 00:00 UTC
	 */
	private boolean buyWeeklyFreeScroll() {
		logInfo("Attempting to buy weekly free scroll");

		// Navigate to shop tab
		logDebug("Opening shop tab");
		tapNear(SHOP_TAB_BUTTON);
		sleepTask(1000); // Wait for tab transition

		if (!selectLifeEssenceShop()) {
			logWarning("Life Essence Shop sub-tab was not confirmed; weekly scroll availability is unknown. "
					+ TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "lifeessence", "weekly-scroll-subtab", profile));
			tapNear(EXIT_BUTTON);
			return false;
		}

		// Search for weekly free scroll offer
		ImageSearchResultData scrollOffer = templateSearchHelper.locatePattern(
				TemplatesEnum.ISLAND_WEEKLY_FREE_SCROLL,
				SearchConfig.builder().build());

		if (!scrollOffer.isFound()) {
			String refreshText = stringHelper.attemptRecognition(
					MARKETPLACE_REFRESH_AREA.topLeft(),
					MARKETPLACE_REFRESH_AREA.bottomRight(),
					2,
					200L,
					dev.frostguard.engine.nav.CommonOCRSettings.MARKETPLACE_REFRESH_SETTINGS,
					LifeEssenceRoutine::marketplaceShowsWeeklyRefresh,
					text -> text);
			if (marketplaceShowsWeeklyRefresh(refreshText)) {
				LocalDateTime nextScrollTime = nextMondayReset(ZonedDateTime.now(ZoneOffset.UTC));
				writeProfileSetting(ConfigurationKeyEnum.LIFE_ESSENCE_NEXT_SCROLL_TIME_STRING,
						nextScrollTime.toString());
				logInfo("Weekly free scroll is absent while Marketplace shows '" + refreshText.trim()
						+ "'. Treating the offer as already claimed this week. Next check at: "
						+ nextScrollTime);
				tapNear(EXIT_BUTTON);
				sleepTask(500);
				return true;
			}

			logWarning("Weekly free scroll offer was not detected; availability is unknown. "
					+ TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "lifeessence", "weekly-scroll-offer", profile));

			tapNear(EXIT_BUTTON);
			return false;
		}

		// Click scroll to open purchase dialog
		logInfo("Weekly free scroll found. Opening purchase dialog.");
		tapInside(scrollOffer);
		sleepTask(500); // Wait for dialog

		// Search for buy button
		ImageSearchResultData buyButton = templateSearchHelper.locatePattern(
				TemplatesEnum.ISLAND_WEEKLY_FREE_SCROLL_BUY_BUTTON,
				SearchConfig.builder().build());

		if (!buyButton.isFound()) {
			logWarning("Weekly scroll purchase control was not detected; outcome is unknown. "
					+ TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "lifeessence", "weekly-scroll-control", profile));
			pressBack(); // Close dialog
			sleepTask(500);
			tapNear(EXIT_BUTTON); // Exit shop
			sleepTask(500);
			return false;
		}

		tapInside(buyButton);
		sleepTask(500);

		ImageSearchResultData offerStillPresent = templateSearchHelper.locatePattern(
				TemplatesEnum.ISLAND_WEEKLY_FREE_SCROLL,
				SearchConfig.builder().build());
		if (!offerStillPresent.isFound()) {
			LocalDateTime nextScrollTime = nextMondayReset(ZonedDateTime.now(ZoneOffset.UTC));
			writeProfileSetting(ConfigurationKeyEnum.LIFE_ESSENCE_NEXT_SCROLL_TIME_STRING, nextScrollTime.toString());
			logInfo("Weekly free scroll purchase confirmed because the offer is gone. Next check at: "
					+ nextScrollTime);
			tapNear(EXIT_BUTTON);
			sleepTask(500);
			return true;
		}

		logWarning("Weekly scroll purchase tap was sent but the offer is still present. "
				+ TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "lifeessence", "weekly-scroll-outcome", profile));
		tapNear(EXIT_BUTTON);
		sleepTask(500);
		return false;
	}

	/**
	 * The Marketplace reopens on the last sub-tab used. The free scroll and the weekly
	 * refresh banner exist only on the Life Essence Shop, so another sub-tab must not be
	 * read as a claimed week or searched for the offer.
	 */
	private boolean selectLifeEssenceShop() {
		if (lifeEssenceShopSelected()) {
			return true;
		}
		for (int attempt = 1; attempt <= 2; attempt++) {
			logInfo("Marketplace is on another sub-tab; selecting Life Essence Shop (attempt "
					+ attempt + "/2).");
			tapNear(LifeEssenceMarketplace.LIFE_ESSENCE_SHOP_TAB);
			sleepTask(800);
			if (lifeEssenceShopSelected()) {
				return true;
			}
		}
		return false;
	}

	private boolean lifeEssenceShopSelected() {
		try {
			RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
			return LifeEssenceMarketplace.lifeEssenceShopSelected(ImageConverter.toBufferedImage(frame));
		} catch (RuntimeException ex) {
			logWarning("Marketplace sub-tab capture failed: " + ex.getClass().getSimpleName()
					+ ": " + ex.getMessage());
			return false;
		}
	}

	static boolean countsAsCompletedRun(boolean weeklyScrollUnresolved) {
		return !weeklyScrollUnresolved;
	}

	/**
	 * Marketplace refresh banner for the weekly shop cycle, e.g. {@code Refreshes In: 6d 00:05:56}.
	 * Present with no free-scroll tile means the weekly offer is already gone, not unknown.
	 */
	static boolean marketplaceShowsWeeklyRefresh(String ocrText) {
		if (ocrText == null || ocrText.isBlank()) {
			return false;
		}
		String normalized = ocrText.toLowerCase(java.util.Locale.ROOT)
				.replaceAll("[^a-z0-9]+", " ")
				.trim()
				.replaceAll("\\s+", " ");
		String compact = normalized.replace(" ", "");
		boolean refresh = normalized.contains("refresh") || compact.contains("refresh");
		boolean daySpan = compact.matches(".*\\d+d.*")
				|| normalized.contains("day");
		return refresh && daySpan;
	}

	static LocalDateTime nextMondayReset(ZonedDateTime nowUtc) {
		ZonedDateTime nextMonday = nowUtc
				.with(TemporalAdjusters.nextOrSame(DayOfWeek.MONDAY))
				.truncatedTo(ChronoUnit.DAYS);
		if (!nextMonday.isAfter(nowUtc)) {
			nextMonday = nextMonday.plusWeeks(1);
		}
		return nextMonday.toLocalDateTime();
	}

	/**
	 * Handle navigation failure by incrementing failure count and rescheduling
	 */
	private void handleNavigationFailure() {
		scheduleRetry("Navigation failed");
	}

	private void handleClaimFailure(int confirmedClaims) {
		logDebug("Exiting Life Essence interface after an unfinished claim");
		tapNear(EXIT_BUTTON);
		sleepTask(1000);
		scheduleRetry("Life Essence claim unfinished after " + confirmedClaims + " confirmed claims");
	}

	private void scheduleRetry(String reason) {
		LifeEssenceRetryPolicy.Decision decision =
				LifeEssenceRetryPolicy.afterFailure(consecutiveFailures);
		consecutiveFailures = decision.persistedFailures();

		writeProfileSetting(ConfigurationKeyEnum.LIFE_ESSENCE_CONSECUTIVE_FAILURES_INT, consecutiveFailures);

		Duration retryDelay = decision.retryDelay();
		LocalDateTime nextAttempt = LocalDateTime.now().plus(retryDelay);

		reschedule(nextAttempt);

		logWarning(reason + ". Consecutive failures: " + consecutiveFailures
				+ ". Task remains enabled and will retry in " + retryDelay.toMinutes()
				+ " minutes at " + nextAttempt);
	}

	/**
	 * Exit Life Essence interface and reschedule task
	 * 
	 * @param claimedCount number of essence items claimed
	 */
	private void exitAndReschedule(int claimedCount) {
		// Exit Life Essence interface
		logDebug("Exiting Life Essence interface");
		tapNear(EXIT_BUTTON);
		sleepTask(1000); // Wait for menu close

		// Reset failure count on successful execution
		if (consecutiveFailures > 0) {
			consecutiveFailures = 0;
			writeProfileSetting(ConfigurationKeyEnum.LIFE_ESSENCE_CONSECUTIVE_FAILURES_INT, 0);
			logInfo("Consecutive failure count reset after successful execution");
		}

		// Calculate next schedule time
		int scheduleOffset = offsetMinutes;

		LocalDateTime nextSchedule = LocalDateTime.now().plusMinutes(scheduleOffset);
		reschedule(nextSchedule);

		logInfo("Life Essence task completed. Claimed: " + claimedCount
				+ ". Next run in: " + GameTimeUtils.formatCountdown(nextSchedule));
	}

	@Override
	protected LaunchPoint getRequiredStartLocation() {
		return LaunchPoint.ANY;
	}

	private record ClaimRun(boolean cleanFinish, int confirmedClaims) {
	}

}
