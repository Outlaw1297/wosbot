package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.NavigationHelper;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.schedule.TaskQueue;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import java.time.LocalDateTime;

public class AllianceTechRoutine extends DelayedTask {

private static final AreaData DONATION_BUTTON_AREA_VALUE = new AreaData(
			new PointData(450, 1000),
			new PointData(580, 1050));

private static final AreaData POPUP_CLOSE_AREA_VALUE = new AreaData(
			new PointData(270, 30),
			new PointData(280, 80));

private static final AreaData ALLIANCE_COINS_BUTTON_AREA_VALUE = new AreaData(
			new PointData(580, 30),
			new PointData(670, 50));

private static final AreaData COIN_COUNT_OCR_AREA_VALUE = new AreaData(
			new PointData(272, 257),
			new PointData(443, 285));

private static final long CATEGORY_SETTLE_MILLIS_VALUE = 500;

private static final int DONATION_TAP_COUNT_VALUE = 25;

private static final int MIN_OFFSET_MINUTES_FLOOR = 10;

private static final int DEFAULT_OFFSET_MINUTES_VALUE = Integer.parseInt(
			ConfigurationKeyEnum.ALLIANCE_TECH_OFFSET_INT.getDefaultValue());

private static final OcrSettingsData COIN_COUNT_OCR_SETTINGS_VALUE = OcrSettingsData.assembler()
			.charWhitelist("0123456789")
			.textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
			.build();

private int offsetMinutes;

private boolean donationsSuccessful;

public AllianceTechRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
		super(profile, tpDailyTask);
	}

@Override
	protected void execute() {

		donationsSuccessful = false;
		hydrateConfiguration();

		if (!reachTechMenu()) {
			LocalDateTime retryAt = AllianceTechSchedule.navFailedRetry(LocalDateTime.now());
			String snapshot = TaskDiagnosticSnapshots.capture(
					emuManager, EMULATOR_NUMBER, "alliancetech", "nav-failed", profile);
			logWarning(routineLogAllianceTechLine(
					"Failed to navigate to Alliance Tech menu. Next check at "
							+ retryAt.format(DATETIME_FORMATTER)
							+ (snapshot.isBlank() ? "" : "; " + snapshot) + "."));
			reschedule(retryAt);
			return;
		}

		AllianceTechTreeScan.Result search = locateDonationButton();
		if (!search.recommendation().isFound()) {
			if (!search.complete()) {
				LocalDateTime retryAt = AllianceTechSchedule.incompleteScanRetry(LocalDateTime.now());
				String snapshot = TaskDiagnosticSnapshots.capture(
						emuManager, EMULATOR_NUMBER, "alliancetech", "scan-incomplete", profile);
				logWarning(routineLogAllianceTechLine(
						"Tech tree scan did not cover every tree. Next check at "
								+ retryAt.format(DATETIME_FORMATTER)
								+ (snapshot.isBlank() ? "" : "; " + snapshot) + "."));
				reschedule(retryAt);
				return;
			}
			LocalDateTime retryAt = AllianceTechSchedule.thumbsAbsentPark(LocalDateTime.now());
			logInfo(routineLogAllianceTechLine(
					"No recommended Tech node was found in any Tech tree. Next check at "
							+ retryAt.format(DATETIME_FORMATTER) + "."));
			reschedule(retryAt);
			return;
		}

		performDonationsFlow();
		donationsSuccessful = true;

		inspectAndTriggerAllianceShop();

		queueNextRun();
	}

@Override
	public boolean provideDailyMissionProgress() {
		return donationsSuccessful;
	}

private void inspectAndTriggerAllianceShop() {
		boolean shopEnabled = profile.getConfig(
				ConfigurationKeyEnum.ALLIANCE_SHOP_ENABLED_BOOL,
				Boolean.class);

		if (!shopEnabled) {
			logDebug(routineLogAllianceTechLine("Alliance Shop is disabled. Skipping shop check."));
			return;
		}

		logInfo(routineLogAllianceTechLine("Alliance Shop enabled. Inspecting current coins."));

		reachCoinsDisplay();

		Integer currentCoins = readNumberValue(COIN_COUNT_OCR_AREA_VALUE.topLeft(), COIN_COUNT_OCR_AREA_VALUE.bottomRight(),
				COIN_COUNT_OCR_SETTINGS_VALUE);

		if (currentCoins == null) {
			logWarning(routineLogAllianceTechLine("Could not read current alliance coins. Skipping shop trigger."));
			return;
		}

		Integer minCoins = profile.getConfig(
				ConfigurationKeyEnum.ALLIANCE_SHOP_MIN_COINS_TO_ACTIVATE_INT,
				Integer.class);

		logInfo(routineLogAllianceTechLine("Current alliance coins: " + currentCoins + ", Minimum required: " + minCoins));

		if (currentCoins > minCoins) {
			triggerAllianceShopRoutineFlow();
		} else {
			logInfo(routineLogAllianceTechLine("Insufficient coins to trigger Alliance Shop task"));
		}
	}

private void triggerAllianceShopRoutineFlow() {
		TaskQueue queue = dev.frostguard.engine.service.ScheduleService.obtain().getCoordinator().getQueue(profile.getId());

		if (queue == null) {
			logError(routineLogAllianceTechLine("Could not retrieve task queue for profile. Cannot trigger shop task."));
			return;
		}

		logInfo(routineLogAllianceTechLine("Triggering Alliance Shop task to execute immediately"));
		queue.runNow(TpDailyTaskEnum.ALLIANCE_SHOP, true);
	}

private String routineLogAllianceTechLine(String note) {
        return "AllianceTechRoutine | " + note;
    }

private void performDonationsFlow() {
		logInfo(routineLogAllianceTechLine("Performing " + DONATION_TAP_COUNT_VALUE + " donations to Alliance Tech"));

		tapInside(
				DONATION_BUTTON_AREA_VALUE.topLeft(),
				DONATION_BUTTON_AREA_VALUE.bottomRight(),
				DONATION_TAP_COUNT_VALUE,
				150

		);

		logInfo(routineLogAllianceTechLine("Donations completed finished cleanly"));
	}

private AllianceTechTreeScan.Result locateDonationButton() {
		logDebug(routineLogAllianceTechLine("Scanning for thumbs-up donation button"));

		ImageSearchResultData thumbsUpResult = findThumbsUp(SearchConfigConstants.SINGLE_WITH_RETRIES);
		AllianceTechTreeScan.Result search = new AllianceTechTreeScan.Result(thumbsUpResult, true);

		if (!thumbsUpResult.isFound()) {
			logInfo(routineLogAllianceTechLine(
					"Thumbs-up marker is not visible at the opened position. Searching all Tech trees."));
			search = searchTechTrees();
		}

		if (search.recommendation().isFound()) {
			logInfo(routineLogAllianceTechLine("Thumbs-up donation button detected. Proceeding with donations."));
			tapInside(search.recommendation());
			sleepTask(500);
		}

		return search;
	}

private AllianceTechTreeScan.Result searchTechTrees() {
		boolean complete = true;
		for (TechCategory category : TechCategory.values()) {
			checkPreemption();
			selectTechCategory(category);
			ImageSearchResultData remembered = findThumbsUp(SearchConfigConstants.QUICK_SEARCH);
			if (remembered.isFound()) {
				logInfo(routineLogAllianceTechLine("Found the thumbs-up marker at the remembered '"
						+ category.label + "' tree position."));
				return new AllianceTechTreeScan.Result(remembered, true);
			}

			logInfo(routineLogAllianceTechLine("Searching the '" + category.label + "' Tech tree."));
			AllianceTechTreeScan.Result scan = AllianceTechTreeScan.scan(treeScanHost(), category.label);
			if (scan.recommendation().isFound()) {
				return scan;
			}
			complete &= scan.complete();
		}
		return new AllianceTechTreeScan.Result(ImageSearchResultData.miss(), complete);
	}

private AllianceTechTreeScan.Host treeScanHost() {
		return new AllianceTechTreeScan.Host() {
			@Override
			public RawImageData capture() {
				return emuManager.captureScreen(EMULATOR_NUMBER);
			}

			@Override
			public void swipe(PointData from, PointData to, int durationMs) {
				AllianceTechRoutine.this.swipe(from, to, durationMs);
			}

			@Override
			public void settle(long millis) {
				sleepTask(millis);
			}

			@Override
			public ImageSearchResultData findRecommendation() {
				checkPreemption();
				return findThumbsUp(SearchConfigConstants.QUICK_SEARCH);
			}

			@Override
			public void debug(String message) {
				logDebug(routineLogAllianceTechLine(message));
			}
		};
	}

private void selectTechCategory(TechCategory category) {
		tapInside(category.tabArea.topLeft(), category.tabArea.bottomRight());
		sleepTask(CATEGORY_SETTLE_MILLIS_VALUE);
	}

private ImageSearchResultData findThumbsUp(SearchConfig searchConfig) {
		ImageSearchResultData current = templateSearchHelper.locatePattern(
				TemplatesEnum.ALLIANCE_TECH_THUMB_UP_CURRENT,
				searchConfig);
		return current.isFound() ? current : templateSearchHelper.locatePattern(
				TemplatesEnum.ALLIANCE_TECH_THUMB_UP,
				searchConfig);
	}

private enum TechCategory {
		GROWTH("Growth", new AreaData(new PointData(22, 236), new PointData(244, 316))),
		TERRITORY("Territory", new AreaData(new PointData(251, 236), new PointData(470, 316))),
		BATTLE("Battle", new AreaData(new PointData(477, 236), new PointData(698, 316)));

		private final String label;
		private final AreaData tabArea;

		TechCategory(String label, AreaData tabArea) {
			this.label = label;
			this.tabArea = tabArea;
		}
	}

private void hydrateConfiguration() {
		int rawOffset = profile.getConfig(
				ConfigurationKeyEnum.ALLIANCE_TECH_OFFSET_INT,
				Integer.class);

		if (rawOffset < MIN_OFFSET_MINUTES_FLOOR) {
			logWarning(routineLogAllianceTechLine("Invalid offset configured: " + rawOffset +
					" minutes. Must be at least " + MIN_OFFSET_MINUTES_FLOOR +
					". Using default: " + DEFAULT_OFFSET_MINUTES_VALUE));
			offsetMinutes = DEFAULT_OFFSET_MINUTES_VALUE;
		} else {
			offsetMinutes = rawOffset;
		}

		logInfo(routineLogAllianceTechLine("Configuration loaded - Offset: " + offsetMinutes + " minutes"));
	}

private void reachCoinsDisplay() {
		logDebug(routineLogAllianceTechLine("Closing donation popup"));
		tapInside(
				POPUP_CLOSE_AREA_VALUE.topLeft(),
				POPUP_CLOSE_AREA_VALUE.bottomRight(),
				3,

				200

		);

		logDebug(routineLogAllianceTechLine("Entering alliance coins popup"));
		tapInside(
				ALLIANCE_COINS_BUTTON_AREA_VALUE.topLeft(),
				ALLIANCE_COINS_BUTTON_AREA_VALUE.bottomRight(),
				1,
				1000

		);
	}

private boolean reachTechMenu() {
		logDebug(routineLogAllianceTechLine("Moving to Alliance Tech menu"));

		if (!navigationHelper.navigateToAllianceMenu(NavigationHelper.AllianceMenu.TECH)) {
			return false;
		}
		if (isTechScreenOpen()) {
			logDebug(routineLogAllianceTechLine("Successfully navigated to Alliance Tech menu"));
			return true;
		}
		ImageSearchResultData techButton = templateSearchHelper.locatePattern(
				TemplatesEnum.ALLIANCE_TECH_BUTTON,
				SearchConfig.builder().withMaxAttempts(2).withDelay(300L).withThreshold(75).build());
		if (!techButton.isFound()) {
			return false;
		}
		logInfo(routineLogAllianceTechLine("Tech screen did not open; tapping Tech once more."));
		tapInside(techButton);
		sleepTask(1500);
		return isTechScreenOpen();
	}

private boolean isTechScreenOpen() {
		return stringHelper.attemptRecognition(
				AllianceTechTreeScan.TITLE,
				2,
				500L,
				LeftMenuTextSettings.WHITE_SETTINGS,
				AllianceTechTreeScan::isTechTitle,
				String::trim) != null;
	}

private void queueNextRun() {
		LocalDateTime nextExecutionTime = LocalDateTime.now().plusMinutes(offsetMinutes);
		reschedule(nextExecutionTime);

		logInfo(routineLogAllianceTechLine("Alliance Tech task finished cleanly. Next execution in " +
				offsetMinutes + " minutes"));
	}
}
