package dev.frostguard.tasks.exploration;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Locale;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;

public class TundraTrekRoutine extends DelayedTask {

    private static final PointData SUPPLY_COUNTER_TOP_LEFT = new PointData(500, 29);
    private static final PointData SUPPLY_COUNTER_BOTTOM_RIGHT = new PointData(590, 49);
    private static final AreaData TIGHT_TIMER_AREA = AreaData.of(526, 592, 627, 616);
    static final OcrSettingsData TIMER_TEXT = LeftMenuTextSettings.WHITE_DURATION;
    static final OcrSettingsData LABEL_TEXT = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .build();
    private static final int OPEN_ATTEMPTS = 2;

    public TundraTrekRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    @Override
    public LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        if (!navigateToTrekSupplies()) {
            return;
        }
        ImageSearchResultData trekClaimButton = locateClaimButton();
        if (trekClaimButton.isFound()) {
            logInfo("Trek Supplies are available. Claiming now...");
            claim(trekClaimButton);
        } else {
            logInfo("Trek Supplies have already been claimed or are not yet available.");
            settle(500);
        }
        scheduleNextSupply();
    }

    private void scheduleNextSupply() {
        Duration countdown = readCountdown(CommonGameAreas.TREK_SUPPLIES_TIMER_OCR_AREA, TIMER_TEXT);
        if (countdown == null) {
            countdown = readCountdown(TIGHT_TIMER_AREA, null);
        }
        LocalDateTime now = now();
        if (countdown != null) {
            LocalDateTime nextRewardTime = now.plus(countdown);
            reschedule(nextRewardTime);
            logInfo("Successfully parsed the next reward time. Rescheduling the task for: "
                    + nextRewardTime.format(DATETIME_FORMATTER));
            return;
        }

        String snapshot = captureSnapshot("reward-timer");
        if (!locateClaimButton().isFound() && showsNextSupply(readNextSupplyLabel())) {
            LocalDateTime fallback = TundraTrekSchedule.nextSupplyRefresh(now, zone());
            reschedule(fallback);
            logWarning("Tundra Trek reward timer is unreadable while Next Supply is shown. "
                    + "Using the fallback 08:00/20:00 UTC supply refresh at "
                    + fallback.format(DATETIME_FORMATTER) + "; " + snapshot + ".");
            return;
        }
        LocalDateTime retryAt = TundraTrekSchedule.supplyTimerRetry(now);
        reschedule(retryAt);
        logWarning("Tundra Trek reward timer is unknown; OCR returned no valid positive duration. Retrying at "
                + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + ".");
    }

    static boolean showsNextSupply(String ocrText) {
        return ocrText != null && ocrText.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "").contains("nextsupply");
    }

    private boolean navigateToTrekSupplies() {
        logInfo("Navigating to Tundra Trek Supplies...");
        String observed = "";
        for (int attempt = 1; attempt <= OPEN_ATTEMPTS; attempt++) {
            SidebarRowLookup.Status row = findSupplyRow();
            if (row == SidebarRowLookup.Status.DESTINATION_ABSENT) {
                LocalDateTime next = TundraTrekSchedule.nextSupplyRefresh(now(), zone());
                reschedule(next);
                logInfo("Trek Supplies is not listed in the Daily sidebar (locked, or hidden after this "
                        + "window's supply was claimed). Next check at the next supply refresh: "
                        + next.format(DATETIME_FORMATTER));
                closeSidebar();
                return false;
            }
            if (row == SidebarRowLookup.Status.SIDEBAR_UNAVAILABLE) {
                observed = "the Daily sidebar could not be searched";
                break;
            }
            if (!openSupplyRow()) {
                observed = "the Trek Supplies row did not open";
                break;
            }
            if (isClaimButtonVisible()) {
                return true;
            }
            // On the map the supply counter position is the gem balance.
            if (leftTheMap()) {
                // The Daily shortcut may open either Dawn Academy or the claim panel directly.
                openSupplyPanel();
                return true;
            }
            observed = "the map was still shown after the sidebar closed";
            if (attempt < OPEN_ATTEMPTS) {
                logDebug("Trek Supplies did not open (" + observed + "); trying once more");
            }
        }
        LocalDateTime retryAt = TundraTrekSchedule.openFailedRetry(now());
        String snapshot = captureSnapshot("supplies-open-failed");
        reschedule(retryAt);
        logWarning("Could not open Trek Supplies; " + observed
                + ". Retrying at " + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + ".");
        return false;
    }

    private boolean leftTheMap() {
        if (!isMapVisible()) {
            return true;
        }
        settle(1500);
        return !isMapVisible();
    }

    private boolean isClaimButtonVisible() {
        return locateClaimButton().isFound();
    }

    SidebarRowLookup.Status findSupplyRow() {
        return navigationHelper.findSidebarDestinationRowWithStatus(SidebarDestination.TUNDRA_TREK_SUPPLIES)
                .status();
    }

    boolean openSupplyRow() {
        return navigationHelper.navigateToSidebarDestination(SidebarDestination.TUNDRA_TREK_SUPPLIES);
    }

    void closeSidebar() {
        navigationHelper.closeSidebar();
    }

    ImageSearchResultData locateClaimButton() {
        return templateSearchHelper.locatePattern(
                TemplatesEnum.TUNDRA_TREK_CLAIM_BUTTON,
                SearchConfigConstants.DEFAULT_SINGLE);
    }

    boolean isMapVisible() {
        return templateSearchHelper.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()
                || templateSearchHelper.locatePattern(TemplatesEnum.GAME_HOME_WORLD,
                SearchConfigConstants.DEFAULT_SINGLE).isFound();
    }

    void openSupplyPanel() {
        tapInside(SUPPLY_COUNTER_TOP_LEFT, SUPPLY_COUNTER_BOTTOM_RIGHT);
        sleepTask(2000);
    }

    void claim(ImageSearchResultData button) {
        tapInside(button);
        sleepTask(3000);
    }

    void settle(long millis) {
        sleepTask(millis);
    }

    Duration readCountdown(AreaData area, OcrSettingsData settings) {
        return durationHelper.attemptRecognition(area, 3, 200L, settings,
                text -> TundraTrekSchedule.supplyCountdown(text) != null,
                TundraTrekSchedule::supplyCountdown);
    }

    String readNextSupplyLabel() {
        return stringHelper.attemptRecognition(CommonGameAreas.TREK_SUPPLIES_NEXT_LABEL_OCR_AREA, 1, 0L,
                LABEL_TEXT, TundraTrekRoutine::showsNextSupply, text -> text);
    }

    String captureSnapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "tundratrek", type, profile);
    }

    LocalDateTime now() {
        return LocalDateTime.now();
    }

    ZoneId zone() {
        return ZoneId.systemDefault();
    }
}
