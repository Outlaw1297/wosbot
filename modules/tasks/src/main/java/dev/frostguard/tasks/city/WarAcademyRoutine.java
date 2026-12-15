package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.engine.helper.SidebarNavigator;
import dev.frostguard.engine.helper.TemplateSearchHelper;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.RegexNumberParser;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.regex.Pattern;

public class WarAcademyRoutine extends DelayedTask {

private static final PointData LEFT_MENU_SWIPE_START_VALUE = new PointData(255, 477);

private static final PointData LEFT_MENU_SWIPE_END_VALUE = new PointData(255, 425);

private static final PointData BUILDING_TAP_CENTER_VALUE = new PointData(360, 790);

private static final PointData REDEEM_TAB_BUTTON_VALUE = new PointData(642, 164);

private static final PointData SHARDS_OCR_TOP_LEFT_VALUE = new PointData(466, 456);

private static final PointData SHARDS_OCR_BOTTOM_RIGHT_VALUE = new PointData(624, 484);

private static final PointData REDEEM_BUTTON_VALUE = new PointData(545, 520);

private static final PointData MAX_SHARDS_BUTTON_LIMIT = new PointData(614, 705);

private static final PointData CONFIRM_BUTTON_VALUE = new PointData(358, 828);

private static final int MIN_RESEARCH_CENTERS_REQUIRED_FLOOR = 2;

private static final int BUILDING_TAP_COUNT_VALUE = 5;

private static final int BUILDING_TAP_DELAY_MS = 100;

private static final int RETRY_DELAY_MINUTES_MS = 5;

private static final OcrSettingsData SHARDS_OCR_SETTINGS_VALUE = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)

            .charWhitelist("0123456789")
            .build();

public WarAcademyRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    enum NavigationOutcome {
        REACHED,
        NOT_UNLOCKED,
        FAILED
    }

@Override
    protected void execute() {

        NavigationOutcome navigation = reachWarAcademy();
        if (navigation == NavigationOutcome.NOT_UNLOCKED) {
            LocalDateTime nextCheck = GameTimeUtils.dailyResetTime();
            logInfo(routineLogWarAcademyLine(
                    "War Academy is not unlocked on this account (only 1 Research Center found in the City sidebar). "
                            + "Next check at " + nextCheck + "."));
            reschedule(nextCheck);
            return;
        }
        if (navigation != NavigationOutcome.REACHED) {
            logWarning(routineLogWarAcademyLine("Could not navigate to War Academy."));
            reschedule(LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS));
            return;
        }

        if (!openUpRedeemSection()) {
            logWarning(routineLogWarAcademyLine("Could not open Redeem section."));
            reschedule(LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS));
            return;
        }

        Integer remainingShards = scanRemainingShards();

        if (remainingShards == null) {
            scheduleOcrRetry("initial shard count was unreadable", "initial-shards");
            return;
        }

        if (remainingShards <= 0) {
            logInfo(routineLogWarAcademyLine("Zero shards available to redeem."));
            reschedule(GameTimeUtils.dailyResetTime());
            return;
        }

        logInfo(routineLogWarAcademyLine(String.format("Detected %d shards to redeem.", remainingShards)));

        redeemMaximumShardsFlow();
        managePostRedemptionCheck(remainingShards);
    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

@Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

private void managePostRedemptionCheck(int initialShards) {
        logInfo(routineLogWarAcademyLine("Inspecting for additional shards after redemption."));

        Integer finalShards = scanRemainingShards();

        if (finalShards == null) {
            scheduleOcrRetry("final shard count was unreadable", "final-shards");
            return;
        }

        if (!redemptionMadeProgress(initialShards, finalShards)) {
            scheduleOcrRetry("shard count did not decrease after the redemption tap", "redemption-unconfirmed");
            return;
        }

        if (finalShards > 0) {
            logInfo(routineLogWarAcademyLine(String.format(
                    "Redeemed shards. %d remain and will wait until the next UTC day.", finalShards)));
        } else {
            logInfo(routineLogWarAcademyLine("Redeemed the available shards. Planning the next run for the next UTC day."));
        }
        reschedule(nextVisitAfterSuccessfulRedeem());
    }

private String routineLogWarAcademyLine(String note) {
        return "WarAcademyRoutine | " + note;
    }

private boolean redeemMaximumShardsFlow() {
        logInfo(routineLogWarAcademyLine("Redeeming maximum available shards."));


        logDebug(routineLogWarAcademyLine("Pressing Redeem button"));
        tapNear(REDEEM_BUTTON_VALUE);
        sleepTask(500);


        logDebug(routineLogWarAcademyLine("Selecting maximum shards"));
        tapNear(MAX_SHARDS_BUTTON_LIMIT);
        sleepTask(100);


        logDebug(routineLogWarAcademyLine("Confirming redemption"));
        tapNear(CONFIRM_BUTTON_VALUE);
        sleepTask(1000);


        logInfo(routineLogWarAcademyLine("Redemption controls were tapped; checking the resulting shard count."));
        return true;
    }

private void scheduleOcrRetry(String reason, String type) {
        LocalDateTime retryAt = LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS);
        String snapshot = TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "waracademy", type, profile);
        logWarning(routineLogWarAcademyLine(reason + "; retrying at "
                + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + "."));
        reschedule(retryAt);
    }

private Integer scanRemainingShards() {
        logInfo(routineLogWarAcademyLine("Reading remaining shards count via OCR."));

        Integer shards = integerHelper.attemptRecognition(
                SHARDS_OCR_TOP_LEFT_VALUE,
                SHARDS_OCR_BOTTOM_RIGHT_VALUE,
                5,
                200L,
                SHARDS_OCR_SETTINGS_VALUE,
                text -> RegexNumberParser.conformsTo(text, Pattern.compile(".*?(\\d+).*")),
                text -> RegexNumberParser.extractByPattern(text, Pattern.compile(".*?(\\d+).*")));

        if (shards != null) {
            logInfo(routineLogWarAcademyLine("Successfully read shards count: " + shards));
        } else {
            logWarning(routineLogWarAcademyLine("Could not read shards count via OCR."));
        }

        return shards;
    }

private boolean openUpRedeemSection() {
        logDebug(routineLogWarAcademyLine("Entering Redeem section"));

        tapNear(REDEEM_TAB_BUTTON_VALUE);
        sleepTask(500);


        return true;
    }

    NavigationOutcome reachWarAcademy() {
        logInfo(routineLogWarAcademyLine("Moving to War Academy."));

        List<ImageSearchResultData> researchCenters = locateResearchCenterRows();
        if (researchCenters.size() == 1) {
            return NavigationOutcome.NOT_UNLOCKED;
        }
        if (researchCenters.size() < MIN_RESEARCH_CENTERS_REQUIRED_FLOOR) {
            logWarning(routineLogWarAcademyLine(String.format("Only detected %d Research Centers, need at least %d.",
                    researchCenters.size(), MIN_RESEARCH_CENTERS_REQUIRED_FLOOR)));
            return NavigationOutcome.FAILED;
        }

        logInfo(routineLogWarAcademyLine(String.format("Detected %d Research Centers.", researchCenters.size())));

        // Bottommost first (War Academy), then any other Research Center row if Go
        // on the first row still does not expose the Research building button.
        List<ImageSearchResultData> candidates = researchCenters.stream()
                .sorted(Comparator.comparingInt((ImageSearchResultData r) -> r.getPoint().getY()).reversed())
                .toList();

        for (int index = 0; index < candidates.size(); index++) {
            if (index > 0) {
                pressBack();
                sleepTask(500);
                researchCenters = locateResearchCenterRows();
                candidates = researchCenters.stream()
                        .sorted(Comparator.comparingInt((ImageSearchResultData r) -> r.getPoint().getY()).reversed())
                        .toList();
                if (index >= candidates.size()) {
                    break;
                }
            }
            ImageSearchResultData row = candidates.get(index);
            logInfo(routineLogWarAcademyLine(String.format(
                    "Opening Research Center row %d/%d at y=%d via Go.",
                    index + 1, candidates.size(), row.getPoint().getY())));
            if (enterWarAcademyFromResearchRow(row)) {
                return NavigationOutcome.REACHED;
            }
        }

        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "waracademy", "research-button-missing", profile);
        logError(routineLogWarAcademyLine("Research button not detected after Go on Research Center rows. "
                + snapshot));
        return NavigationOutcome.FAILED;
    }

    private List<ImageSearchResultData> locateResearchCenterRows() {
        marchHelper.openLeftMenuCitySection(true);

        logDebug(routineLogWarAcademyLine("Swiping to reveal Research Centers"));
        // War Academy is below the first City viewport. A short swipe leaves only one Research Center.
        swipe(new PointData(240, 760), new PointData(240, 280), 800);
        sleepTask(400);
        swipe(new PointData(240, 760), new PointData(240, 280), 800);
        sleepTask(500);

        return templateSearchHelper.locateAllPatterns(
                TemplatesEnum.GAME_HOME_SHORTCUTS_RESEARCH_CENTER,
                SearchConfigConstants.MULTIPLE_RESULTS);
    }

    /**
     * Research rows open through the blue Go control, not the left icon. Tapping
     * the icon left the camera on the wrong building and never showed Research.
     */
    private boolean enterWarAcademyFromResearchRow(ImageSearchResultData researchRow) {
        if (!tapResearchRowGo(researchRow)) {
            logWarning(routineLogWarAcademyLine(
                    "Go control missing on Research Center row; falling back to icon + building taps."));
            tapInside(researchRow);
            sleepTask(1000);
            tapInside(BUILDING_TAP_CENTER_VALUE, BUILDING_TAP_CENTER_VALUE,
                    BUILDING_TAP_COUNT_VALUE, BUILDING_TAP_DELAY_MS);
            sleepTask(1000);
        }

        ImageSearchResultData researchButton = templateSearchHelper.locatePattern(
                TemplatesEnum.BUILDING_BUTTON_RESEARCH,
                SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!researchButton.isFound()) {
            logDebug(routineLogWarAcademyLine(
                    "Research button missing after Go; retrying one building-center tap."));
            tapInside(BUILDING_TAP_CENTER_VALUE, BUILDING_TAP_CENTER_VALUE, 1, BUILDING_TAP_DELAY_MS);
            sleepTask(800);
            researchButton = templateSearchHelper.locatePattern(
                    TemplatesEnum.BUILDING_BUTTON_RESEARCH,
                    SearchConfigConstants.SINGLE_WITH_RETRIES);
        }
        if (!researchButton.isFound()) {
            return false;
        }

        logDebug(routineLogWarAcademyLine("Entering Research section"));
        tapInside(researchButton);
        sleepTask(500);

        ImageSearchResultData warAcademyUI = templateSearchHelper.locatePattern(
                TemplatesEnum.VALIDATION_WAR_ACADEMY_UI,
                SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!warAcademyUI.isFound()) {
            logWarning(routineLogWarAcademyLine("War Academy UI validation did not complete for this row."));
            return false;
        }

        logInfo(routineLogWarAcademyLine("Successfully navigated to War Academy."));
        return true;
    }

    private boolean tapResearchRowGo(ImageSearchResultData researchRow) {
        AreaData goArea = SidebarNavigator.rowActionAreaFor(researchRow);
        TemplateSearchHelper.SearchConfig goSearch = TemplateSearchHelper.SearchConfig.builder()
                .withArea(goArea)
                .withMaxAttempts(2)
                .withThreshold(88)
                .withDelay(200L)
                .build();

        ImageSearchResultData go = templateSearchHelper.locatePattern(
                TemplatesEnum.SIDEBAR_GO_ACTION, goSearch);
        if (!go.isFound()) {
            go = templateSearchHelper.locatePattern(
                    TemplatesEnum.SIDEBAR_GO_ACTION_NOTIFICATION, goSearch);
        }
        if (!go.isFound()) {
            return false;
        }
        tapInside(go);
        sleepTask(2000);
        return true;
    }

static LocalDateTime nextVisitAfterSuccessfulRedeem() {
        return GameTimeUtils.dailyResetTime();
    }

static boolean redemptionMadeProgress(int initialShards, int finalShards) {
        return initialShards > 0 && finalShards < initialShards;
}
}
