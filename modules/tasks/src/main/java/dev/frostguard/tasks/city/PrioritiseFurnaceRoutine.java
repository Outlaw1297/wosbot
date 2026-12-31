package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.domain.TaskStateData;
import dev.frostguard.engine.service.TaskManagementService;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.engine.helper.SidebarHandle;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.nav.SidebarSection;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import org.jetbrains.annotations.NotNull;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_FURNACE;
import static dev.frostguard.api.configs.TemplatesEnum.MARCH_QUEUE_STATUS_IDLE;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_SHORTCUTS_OBTAIN;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_SHORTCUTS_UPGRADE_TEXT;
import static dev.frostguard.api.configs.TemplatesEnum.GAME_HOME_WORLD;
import static dev.frostguard.engine.nav.LeftMenuTextSettings.*;

public class PrioritiseFurnaceRoutine extends DelayedTask {

/**
 * The furnace is the building in the middle of the city view. On the 11 Nov
 * 2026 frame its body is inside (264, 445)-(452, 774). Survivor Status has no
 * Go shortcut; those menu taps are not used.
 */
static final PointData FURNACE_CENTER = new PointData(360, 610);

/** The dialog after the orange entry. Finish is left of x=450. */
static final int FURNACE_CONFIRM_MIN_SCORE = 75;

static final AreaData FURNACE_CONFIRM_SEARCH =
        new AreaData(new PointData(350, 900), new PointData(700, 1255));

static final AreaData FURNACE_CONFIRM_LABEL =
        new AreaData(new PointData(461, 1171), new PointData(581, 1211));

static final PointData FURNACE_CONFIRM_TAP = new PointData(521, 1191);

private static final AreaData FURNACE_CONFIRM_TIMER =
        new AreaData(new PointData(461, 1205), new PointData(680, 1250));

private enum FurnaceOpen {
    BUSY,
    ENTRY,
    MISSED
}

private enum FurnaceConfirm {
    STARTED,
    BACKED_OUT,
    MISSING
}

/**
 * Same row bounds as City Upgrade / the 10 Nov 2026 Idle fixture. Narrower
 * value-only crops still match Idle on that frame, but the shared bounds keep
 * Busy timers and Idle labels aligned with UpgradeBuildingsRoutine.
 */
private static final AreaData QUEUE_AREA_1_VALUE = new AreaData(new PointData(95, 370), new PointData(358, 407));

private static final AreaData QUEUE_AREA_2_VALUE = new AreaData(new PointData(95, 443), new PointData(358, 480));

private static final long CITY_SIDEBAR_SETTLE_MS = 400L;

private static final long UNREADABLE_QUEUE_RETRY_MINUTES = 5L;

private static final int SIDEBAR_ABSENCE_CHECKS = 2;

private final List<AreaData> queues = new ArrayList<>(Arrays.asList(QUEUE_AREA_1_VALUE, QUEUE_AREA_2_VALUE));

private int retryCount = 0;

public PrioritiseFurnaceRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTaskEnum) {
        super(profile, tpDailyTaskEnum);
    }

@Override
    protected void execute() {
        if (Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.CITY_UPGRADE_FURNACE_BOOL, Boolean.class))) {
            // City Upgrade already runs this furnace check first; a second visit repeats it.
            LocalDateTime next = CityUpgradeSchedule.followCityUpgrade(LocalDateTime.now(), cityUpgradeNextRun());
            this.reschedule(next);
            logInfo(routineLogPrioritiseFurnaceLine(
                    "City Upgrade Furnace already checks the furnace first. Skipping this visit until " + next));
            return;
        }
        FurnaceUpgradeHandoff.Outcome outcome = attemptFurnaceUpgrade();
        if (outcome == FurnaceUpgradeHandoff.Outcome.SIDEBAR) {
            continueWithSidebarUpgrades();
        }
    }

LocalDateTime cityUpgradeNextRun() {
        TaskStateData state = TaskManagementService.shared().lookupTaskState(
                profile.getId(), TpDailyTaskEnum.CITY_UPGRADE_FURNACE.getId());
        return state == null || !state.isScheduled() ? null : state.getNextExecutionTime();
    }

/**
 * Reads the construction queues first. The furnace is opened only when a
 * queue is idle. {@link FurnaceUpgradeHandoff.Outcome#STARTED} means that
 * upgrade was started. {@link FurnaceUpgradeHandoff.Outcome#SIDEBAR} means a
 * queue is still free and the furnace was not started. {@link
 * FurnaceUpgradeHandoff.Outcome#WAIT} means no queue was free, so the furnace
 * was not opened and the next run is already scheduled from the busy queues.
 */
FurnaceUpgradeHandoff.Outcome attemptFurnaceUpgrade() {

        ImageSearchResultData worldResult = templateSearchHelper.locatePattern(GAME_HOME_WORLD,
                SearchConfigConstants.DEFAULT_SINGLE);
        ImageSearchResultData cityResult = templateSearchHelper.locatePattern(GAME_HOME_FURNACE,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (worldResult.isFound()) {
            logInfo(routineLogPrioritiseFurnaceLine("World image detected (Not on correct screen). Pressing to navigate."));
            tapInside(worldResult);
        } else if (cityResult.isFound()) {
            logInfo(routineLogPrioritiseFurnaceLine("City image detected. Screen state validated."));
        } else {
            logInfo(routineLogPrioritiseFurnaceLine("Neither World nor City image detected."));
        }


        if (cityHasNoSidebar()) {
            logInfo(routineLogPrioritiseFurnaceLine(
                    "This city has no left sidebar yet. Going to the furnace directly."));
            SmallCityFurnaceVisit visit = new SmallCityFurnaceVisit(profile, getTpTask());
            this.reschedule(visit.upgrade());
            visit.returnToCity();
            return FurnaceUpgradeHandoff.Outcome.STARTED;
        }

        List<QueueReadout> queueResults = readBuildingQueues();
        logQueueSummaryFlow(queueResults);

        boolean hasIdleQueue = queueResults.stream()
                .anyMatch(result -> result.state.status == QueueMood.IDLE ||
                        result.state.status == QueueMood.IDLE_TEMP);

        if (!hasIdleQueue) {
            boolean unreadable = queuesUnreadable(queueResults);
            if (unreadable) {
                logInfo(routineLogPrioritiseFurnaceLine(
                        "Construction queues are unreadable. The furnace was not checked; "
                                + "continuing with left-sidebar upgrades."));
            } else {
                logInfo(routineLogPrioritiseFurnaceLine(
                        "No construction queue is available. The furnace was not checked."));
                deferBasedOnBusyQueues(queueResults);
            }
            return FurnaceUpgradeHandoff.decide(false, false, unreadable);
        }


        FurnaceOpen opened = selectCenteredFurnace();
        if (opened == FurnaceOpen.BUSY) {
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Furnace is busy. Upgrade was not tapped."));
            leaveFurnacePanel();
            return FurnaceUpgradeHandoff.Outcome.SIDEBAR;
        }
        if (opened == FurnaceOpen.ENTRY) {
            FurnaceConfirm confirmed = confirmBlueFurnaceUpgrade();
            if (confirmed == FurnaceConfirm.STARTED) {
                return FurnaceUpgradeHandoff.Outcome.STARTED;
            }
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Furnace upgrade was not started."));
            if (confirmed == FurnaceConfirm.MISSING) {
                leaveFurnacePanel();
            }
            return FurnaceUpgradeHandoff.Outcome.SIDEBAR;
        }

        sleepTask(200);


        for (int k = 0; k < 3; k++) {
            logInfo(routineLogPrioritiseFurnaceLine("Step 4 Loop iteration: " + (k + 1)));

            ImageSearchResultData upgradeTextResult = templateSearchHelper.locatePattern(
                    GAME_HOME_SHORTCUTS_UPGRADE_TEXT,
                    SearchConfigConstants.DEFAULT_SINGLE);

            if (upgradeTextResult.isFound()) {
                logInfo(routineLogPrioritiseFurnaceLine("upgradetext.png detected in Step 4. Pressing it."));


                long minutesToWait = 60;

                try {
                    emuManager.captureScreen(EMULATOR_NUMBER);

                    OcrSettingsData[] settingsToTry = {
                            WHITE_SETTINGS,
                            WHITE_DAY_DURATION,
                            RED_SETTINGS,
                            ORANGE_SETTINGS,
                    };

                    AreaData timeArea = new AreaData(new PointData(480, 1045), new PointData(596, 1070));
                    boolean timeFound = false;

                    for (OcrSettingsData ocrPreset : settingsToTry) {
                        String ocrText = emuManager.readText(
                                EMULATOR_NUMBER,
                                timeArea.topLeft(),
                                timeArea.bottomRight(),
                                ocrPreset,
                                true).trim();

                        logDebug(routineLogPrioritiseFurnaceLine("OCR result with ocrPreset " + ocrPreset.getClass().getSimpleName() + ": '" + ocrText
                                + "'"));

                        Duration upgradeTime = BuildingQueueTimer.parse(ocrText);
                        if (upgradeTime != null) {
                            minutesToWait = upgradeTime.toMinutes();
                            timeFound = true;
                            logInfo(routineLogPrioritiseFurnaceLine("OCR finished cleanly. Time detected: "
                                    + GameTimeUtils.formatDuration(upgradeTime) + " (" + minutesToWait + " minutes)"));
                            break;
                        }
                    }
                    if (!timeFound) {
                        logWarning(routineLogPrioritiseFurnaceLine("Could not parse time from OCR. Using default 60 minutes."));
                    }

                } catch (Exception e) {
                    logError(routineLogPrioritiseFurnaceLine("Issue while OCR time extraction: " + e.getMessage()));
                }

                tapInside(upgradeTextResult);
                sleepTask(1000);

                tapNear(new PointData(362, 581));


                LocalDateTime rescheduleTime;
                if (minutesToWait > 30) {
                    long halfTime = minutesToWait / 2;
                    rescheduleTime = LocalDateTime.now().plusMinutes(halfTime);
                    logInfo(routineLogPrioritiseFurnaceLine("Wait time exceeds 30 minutes (" + minutesToWait + " min). Planning next run for half time: " +
                            halfTime + " minutes from now"));
                } else if (minutesToWait < 5) {
                    rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
                    logInfo(routineLogPrioritiseFurnaceLine("Wait time is less than 5 minutes. Keeping normal schedule: " +
                            minutesToWait + " minutes from now"));
                } else {
                    rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
                    logInfo(routineLogPrioritiseFurnaceLine("Wait time is " + minutesToWait + " minutes. Using normal schedule"));
                }

                this.retryCount = 0;

                this.reschedule(rescheduleTime);
                return FurnaceUpgradeHandoff.Outcome.STARTED;
            } else {


                for (int m = 0; m < 3; m++) {
                    logInfo(routineLogPrioritiseFurnaceLine("Obtain loop iteration: " + (m + 1)));
                    ImageSearchResultData obtainResult = templateSearchHelper.locatePattern(
                            GAME_HOME_SHORTCUTS_OBTAIN,
                            SearchConfigConstants.DEFAULT_SINGLE);

                    if (!obtainResult.isFound()) {
                        break;
                    }
                    logInfo(routineLogPrioritiseFurnaceLine("obtain.png detected. Opening Obtain more."));
                    tapInside(obtainResult);
                    sleepTask(500);
                    ImageSearchResultData replenish = templateSearchHelper.locatePattern(
                            TemplatesEnum.REPLENISH_ALL_BUTTON, SearchConfigConstants.DEFAULT_SINGLE);
                    if (!replenish.isFound()) {
                        ReplenishAllButton.State state = ReplenishAllButton.classify(
                                ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER)));
                        if (state == ReplenishAllButton.State.DISABLED) {
                            LocalDateTime parkUntil = CityUpgradeSchedule.resourceShortfallPark(
                                    LocalDateTime.now());
                            logInfo(routineLogPrioritiseFurnaceLine(
                                    "Replenish All is grey on Obtain more. Not spending gems. Next check at "
                                            + parkUntil + "; "
                                            + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER,
                                                    "cityupgrade", "resources-shortfall-parked", profile)));
                            this.reschedule(parkUntil);
                            leaveFurnacePanel();
                            return FurnaceUpgradeHandoff.Outcome.STARTED;
                        }
                        logWarning(routineLogPrioritiseFurnaceLine(
                                "Obtain more opened without a usable Replenish All control."));
                        break;
                    }
                    tapInside(replenish);
                    sleepTask(200);
                    tapNear(new PointData(519, 1040));
                    sleepTask(500);
                }
            }
        }


        logInfo(routineLogPrioritiseFurnaceLine(
                "Furnace upgrade was not started."));
        leaveFurnacePanel();
        return FurnaceUpgradeHandoff.decide(false, true, false);
    }

/** Two frames without the handle, so a passing effect over it cannot reroute a developed city. */
private boolean cityHasNoSidebar() {
        for (int check = 0; check < SIDEBAR_ABSENCE_CHECKS; check++) {
            if (check > 0) {
                sleepTask(800);
            }
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            ImageSearchResultData home = emuManager.locatePattern(EMULATOR_NUMBER, frame,
                    GAME_HOME_FURNACE, SearchConfigConstants.DEFAULT_SINGLE.getThreshold());
            if (!home.isFound() || SidebarHandle.isVisible(ImageConverter.toBufferedImage(frame))) {
                return false;
            }
        }
        return true;
    }

/**
 * Closes the queue menu and taps the furnace in the middle of the city.
 * Returns {@link FurnaceOpen#BUSY} when Finish and Speedup must stay untapped.
 */
private FurnaceOpen selectCenteredFurnace() {
        marchHelper.closeLeftMenu();
        sleepTask(400);
        logInfo(routineLogPrioritiseFurnaceLine(
                "Selecting the furnace in the middle of the city at ("
                        + FURNACE_CENTER.getX() + ", " + FURNACE_CENTER.getY() + ")"));
        tapNear(FURNACE_CENTER, 8);
        sleepTask(800);
        for (int poll = 0; poll < 2; poll++) {
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            FurnaceOpen fromFrame = classifyOpenedFurnace(frame);
            if (fromFrame != FurnaceOpen.MISSED) {
                return fromFrame;
            }
            if (poll == 0) {
                sleepTask(400);
            }
        }
        tapNear(FURNACE_CENTER, 8);
        sleepTask(800);
        return classifyOpenedFurnace(emuManager.captureScreen(EMULATOR_NUMBER));
    }

/** Classifies the furnace panel or radial menu from one captured frame. */
private FurnaceOpen classifyOpenedFurnace(RawImageData frame) {
        if (tapFurnacePanelUpgrade(frame)) {
            return FurnaceOpen.ENTRY;
        }
        FurnacePanelDetector.Matcher matcher = matcherOn(frame);
        FurnacePanelDetector.Evidence evidence = FurnacePanelDetector.inspect(matcher);
        if (evidence.busyDetail()) {
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Busy furnace detail panel detected; Finish/Speedup stay untapped."));
            return FurnaceOpen.BUSY;
        }
        CityUpgradeAction.Decision radial = CityUpgradeAction.inspect(
                matcher, ImageConverter.toBufferedImage(frame));
        if (radial.busy()) {
            return FurnaceOpen.BUSY;
        }
        PointData upgrade = radial.upgrade();
        if (upgrade != null) {
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Tapping the furnace upgrade action at ("
                            + upgrade.getX() + ", " + upgrade.getY() + ")"));
            tapNear(upgrade, 8);
            sleepTask(700);
            return FurnaceOpen.ENTRY;
        }
        return FurnaceOpen.MISSED;
    }

private FurnacePanelDetector.Matcher matcherOn(RawImageData frame) {
        return (template, area, threshold) -> emuManager.locatePattern(
                EMULATOR_NUMBER, frame, template, area.topLeft(), area.bottomRight(), threshold);
    }

private boolean isCoveredFurnaceConfirm(RawImageData frame) {
        return UpgradeConfirmationEvidence.coveredFurnaceConfirm(
                matcherOn(frame), ImageConverter.toBufferedImage(frame)) != null;
    }

static boolean acceptsFurnaceConfirmation(ImageSearchResultData result) {
        if (result == null || !result.isFound() || result.getMatchScore() < FURNACE_CONFIRM_MIN_SCORE) {
            return false;
        }
        PointData point = result.getPoint();
        return point.getX() >= 450 && point.getX() <= 650
                && point.getY() >= 1100 && point.getY() <= 1255;
    }

private FurnaceConfirm confirmBlueFurnaceUpgrade() {
        for (int attempt = 0; attempt < 3; attempt++) {
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            ImageSearchResultData upgrade = emuManager.locatePattern(
                    EMULATOR_NUMBER, frame, GAME_HOME_SHORTCUTS_UPGRADE_TEXT,
                    FURNACE_CONFIRM_SEARCH.topLeft(), FURNACE_CONFIRM_SEARCH.bottomRight(),
                    FURNACE_CONFIRM_MIN_SCORE);
            PointData tap = null;
            if (acceptsFurnaceConfirmation(upgrade)) {
                tap = upgrade.getPoint();
            } else if (isCoveredFurnaceConfirm(frame) || labelReadsUpgrade()) {
                tap = FURNACE_CONFIRM_TAP;
            }
            if (tap == null) {
                sleepTask(400);
                continue;
            }
            if (!upgradeButtonIsBlue(frame)) {
                logInfo(routineLogPrioritiseFurnaceLine(
                        "Furnace Upgrade button is grey. Backing out of the menu twice."));
                backOutOfFurnaceMenus();
                return FurnaceConfirm.BACKED_OUT;
            }
            Long minutes = readFurnaceConfirmMinutes();
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Tapping the blue furnace Upgrade button at ("
                            + tap.getX() + ", " + tap.getY() + ")"));
            tapNear(tap, 8);
            sleepTask(800);
            RawImageData after = emuManager.captureScreen(EMULATOR_NUMBER);
            ImageSearchResultData stillThere = emuManager.locatePattern(
                    EMULATOR_NUMBER, after, GAME_HOME_SHORTCUTS_UPGRADE_TEXT,
                    FURNACE_CONFIRM_SEARCH.topLeft(), FURNACE_CONFIRM_SEARCH.bottomRight(),
                    FURNACE_CONFIRM_MIN_SCORE);
            if (acceptsFurnaceConfirmation(stillThere) || isCoveredFurnaceConfirm(after) || labelReadsUpgrade()) {
                logInfo(routineLogPrioritiseFurnaceLine(
                        "Blue Upgrade stayed on screen. Backing out of the menu twice."));
                backOutOfFurnaceMenus();
                return FurnaceConfirm.BACKED_OUT;
            }
            scheduleStartedFurnace(minutes);
            return FurnaceConfirm.STARTED;
        }
        return FurnaceConfirm.MISSING;
    }

private boolean upgradeButtonIsBlue(RawImageData frame) {
        try {
            return FurnaceConfirmButton.isEnabled(ImageConverter.toBufferedImage(frame));
        } catch (RuntimeException ex) {
            return false;
        }
    }

private void backOutOfFurnaceMenus() {
        pressBack();
        sleepTask(700);
        pressBack();
        sleepTask(700);
    }

private boolean labelReadsUpgrade() {
        for (OcrSettingsData preset : new OcrSettingsData[] {
                WHITE_SETTINGS, WHITE_NUMBERS, ORANGE_SETTINGS }) {
            try {
                String text = emuManager.readText(
                        EMULATOR_NUMBER,
                        FURNACE_CONFIRM_LABEL.topLeft(), FURNACE_CONFIRM_LABEL.bottomRight(),
                        preset, true).trim();
                if (text.toLowerCase().contains("upgrade")) {
                    return true;
                }
            } catch (Exception ignored) {
                return false;
            }
        }
        return false;
    }

private Long readFurnaceConfirmMinutes() {
        AreaData[] areas = { FURNACE_CONFIRM_TIMER, FURNACE_CONFIRM_LABEL };
        for (AreaData area : areas) {
            for (OcrSettingsData preset : new OcrSettingsData[] {
                    WHITE_SETTINGS, WHITE_NUMBERS, ORANGE_SETTINGS }) {
                try {
                    String text = emuManager.readText(
                            EMULATOR_NUMBER,
                            area.topLeft(), area.bottomRight(),
                            preset, true).trim();
                    Long minutes = minutesFromUpgradeText(text);
                    if (minutes != null) {
                        return minutes;
                    }
                } catch (Exception ignored) {
                    return null;
                }
            }
        }
        return null;
    }

static Long minutesFromUpgradeText(String ocrText) {
        if (ocrText == null || ocrText.isBlank()) {
            return null;
        }
        String cleaned = ocrText.replaceAll("[^0-9dD]", "");
        boolean dayClock = cleaned.matches("(?i).*\\d+d\\d{4,8}.*");
        boolean clock = ocrText.matches(".*\\d{1,2}:\\d{2}:\\d{2}.*");
        if (!dayClock && !clock) {
            return null;
        }
        long total = 0;
        java.util.regex.Matcher days = java.util.regex.Pattern.compile("(?i)(\\d+)d").matcher(cleaned);
        String rest = cleaned;
        if (days.find()) {
            total += Long.parseLong(days.group(1)) * 24 * 60;
            rest = cleaned.substring(days.end());
        }
        String digits = rest.replaceAll("\\D", "");
        if (digits.length() >= 4) {
            total += Long.parseLong(digits.substring(0, 2)) * 60;
            total += Long.parseLong(digits.substring(2, 4));
        }
        return total > 0 ? total : null;
    }

private void scheduleStartedFurnace(Long minutes) {
        long minutesToWait = minutes == null ? 60 : minutes;
        LocalDateTime rescheduleTime;
        if (minutes == null) {
            rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Upgrade timer was not read. Fallback next visit in 60 minutes at " + rescheduleTime));
        } else if (minutesToWait > 30) {
            long halfTime = minutesToWait / 2;
            rescheduleTime = LocalDateTime.now().plusMinutes(halfTime);
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Wait time exceeds 30 minutes (" + minutesToWait
                            + " min). Planning next run for half time: " + halfTime + " minutes from now"));
        } else {
            rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Wait time is " + minutesToWait + " minutes. Using normal schedule"));
        }
        this.retryCount = 0;
        this.reschedule(rescheduleTime);
    }

private boolean tapFurnacePanelUpgrade(RawImageData frame) {
        FurnacePanelDetector.Evidence evidence = FurnacePanelDetector.inspect(
                (template, area, threshold) -> emuManager.locatePattern(
                        EMULATOR_NUMBER, frame, template,
                        area.topLeft(), area.bottomRight(), threshold));
        if (!evidence.actionable()) {
            return false;
        }
        PointData upgrade = evidence.upgrade().getPoint();
        logInfo(routineLogPrioritiseFurnaceLine(
                "Tapping the furnace Upgrade button at ("
                        + upgrade.getX() + ", " + upgrade.getY() + ")"));
        tapNear(upgrade, 8);
        sleepTask(700);
        return true;
    }

private void leaveFurnacePanel() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        FurnacePanelDetector.Evidence evidence = FurnacePanelDetector.inspect(
                (template, area, threshold) -> emuManager.locatePattern(
                        EMULATOR_NUMBER, frame, template,
                        area.topLeft(), area.bottomRight(), threshold));
        if (!evidence.panelVisible()) {
            return;
        }
        logInfo(routineLogPrioritiseFurnaceLine(
                "Closing the furnace panel before other building upgrades."));
        pressBack();
        sleepTask(500);
    }

private void continueWithSidebarUpgrades() {
        logInfo(routineLogPrioritiseFurnaceLine(
                "Furnace could not be built. Continuing with building upgrades from the left sidebar."));
        retryCount = 0;
        UpgradeBuildingsRoutine upgrades = new UpgradeBuildingsRoutine(
                profile, TpDailyTaskEnum.CITY_UPGRADE_FURNACE);
        upgrades.executeSidebarUpgrades();
        this.reschedule(upgrades.getScheduled());
    }

enum QueueMood {
        IDLE,

        BUSY,

        NOT_PURCHASED,

        IDLE_TEMP,

        UNKNOWN

    }

record QueueSnapshot(QueueMood status, Duration timeRemaining) {
    }

record QueueReadout(int queueNumber, AreaData queueArea, QueueSnapshot state) {

        @Override
        public @NotNull String toString() {
            StringBuilder sb = new StringBuilder();
            sb.append("Queue ").append(queueNumber).append(": ");
            sb.append(state.status);
            if (state.timeRemaining != null) {
                sb.append(" (").append(GameTimeUtils.formatDuration(state.timeRemaining)).append(")");
            }
            return sb.toString();
        }
    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

private String routineLogPrioritiseFurnaceLine(String note) {
        return "PrioritiseFurnaceRoutine | " + note;
    }

private void deferBasedOnBusyQueues(List<QueueReadout> queueResults) {
        logInfo(routineLogPrioritiseFurnaceLine("Zero IDLE queues available. Inspecting BUSY queues to reschedule..."));
        this.retryCount = 0;


        QueueReadout shortestBusyQueue = queueResults.stream()
                .filter(result -> result.state.status == QueueMood.BUSY && result.state.timeRemaining != null)
                .min((q1, q2) -> q1.state.timeRemaining.compareTo(q2.state.timeRemaining))
                .orElse(null);

        if (shortestBusyQueue != null) {
            long minutesToWait = shortestBusyQueue.state.timeRemaining.toMinutes();
            LocalDateTime rescheduleTime;

            if (minutesToWait > 30) {

                long halfTime = minutesToWait / 2;
                rescheduleTime = LocalDateTime.now().plusMinutes(halfTime);
                logInfo(routineLogPrioritiseFurnaceLine("Wait time exceeds 30 minutes (" + minutesToWait + " min). Planning next run for half time: " +
                        halfTime + " minutes from now"));
            } else if (minutesToWait < 5) {
                rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
                logInfo(routineLogPrioritiseFurnaceLine("Wait time is less than 5 minutes. Keeping normal schedule: " +
                        minutesToWait + " minutes from now"));
            } else {
                rescheduleTime = LocalDateTime.now().plusMinutes(minutesToWait);
                logInfo(routineLogPrioritiseFurnaceLine("Wait time is " + minutesToWait + " minutes. Using normal schedule"));
            }

            logInfo(routineLogPrioritiseFurnaceLine("Shortest busy queue: Queue " + shortestBusyQueue.queueNumber +
                    " with " + GameTimeUtils.formatDuration(shortestBusyQueue.state.timeRemaining) + " remaining"));
            logInfo(routineLogPrioritiseFurnaceLine("Planning next run task for: " + rescheduleTime));

            this.reschedule(rescheduleTime);
            return;
        }

        if (queuesUnreadable(queueResults)) {
            LocalDateTime rescheduleTime = LocalDateTime.now().plusMinutes(UNREADABLE_QUEUE_RETRY_MINUTES);
            this.reschedule(rescheduleTime);
            logWarning(routineLogPrioritiseFurnaceLine(
                    "Construction queues stayed unreadable. Retrying in "
                            + UNREADABLE_QUEUE_RETRY_MINUTES + " minutes at "
                            + rescheduleTime + "; "
                            + TaskDiagnosticSnapshots.capture(
                                    emuManager, EMULATOR_NUMBER, "cityupgrade", "queues-unreadable", profile)));
            return;
        }

        LocalDateTime rescheduleTime = LocalDateTime.now().plusHours(1);
        this.reschedule(rescheduleTime);
        logWarning(routineLogPrioritiseFurnaceLine(
                "Zero BUSY queues with time information detected. Planning next run for 1 hour: "
                        + rescheduleTime));
    }

private static boolean queuesUnreadable(List<QueueReadout> queueResults) {
        if (queueResults == null || queueResults.isEmpty()) {
            return true;
        }
        return queueResults.stream().allMatch(result -> result.state.status == QueueMood.UNKNOWN);
    }

/** Opens the City sidebar through the shared navigator, reopening it once when no queue reads. */
List<QueueReadout> readBuildingQueues() {
        List<QueueReadout> results = openCitySidebar() ? inspectAllQueues() : List.of();
        if (queuesUnreadable(results)) {
            logInfo(routineLogPrioritiseFurnaceLine(
                    "Construction queues were unreadable. Reopening the City sidebar and reading again."));
            closeCitySidebar();
            if (openCitySidebar()) {
                results = inspectAllQueues();
            }
        }
        if (results.isEmpty()) {
            logWarning(routineLogPrioritiseFurnaceLine(
                    "The City sidebar did not open, so the construction queues were not read."));
        }
        for (QueueReadout result : results) {
            if (result.state.status == QueueMood.UNKNOWN) {
                logQueueStateFlow(result.queueNumber, result.state);
            }
        }
        return results;
    }

boolean openCitySidebar() {
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        if (!navigationHelper.openSidebarSection(SidebarSection.CITY)) {
            return false;
        }
        sleepTask(CITY_SIDEBAR_SETTLE_MS);
        return true;
    }

void closeCitySidebar() {
        navigationHelper.closeSidebar();
        sleepTask(CITY_SIDEBAR_SETTLE_MS);
    }

private void logQueueSummaryFlow(List<QueueReadout> queueResults) {
        logInfo(routineLogPrioritiseFurnaceLine("=== Queue Analysis Summary ==="));
        for (QueueReadout result : queueResults) {
            logInfo(routineLogPrioritiseFurnaceLine(result.toString()));
        }
    }

    static Duration queueTimeRemaining(String ocrText) {
        return BuildingQueueTimer.parse(ocrText);
    }

private void logQueueStateFlow(int queueIndex, QueueSnapshot state) {
        logQueueStateFlow(queueIndex, state, true);
    }

private void logQueueStateFlow(int queueIndex, QueueSnapshot state, boolean reportUnknown) {
        switch (state.status) {
            case IDLE:
                logInfo(routineLogPrioritiseFurnaceLine("Queue " + queueIndex + " is IDLE - available for use"));
                break;
            case BUSY:
                logInfo(routineLogPrioritiseFurnaceLine("Queue " + queueIndex + " is BUSY - Time remaining: " + GameTimeUtils.formatDuration(state.timeRemaining)));
                break;
            case NOT_PURCHASED:
                logInfo(routineLogPrioritiseFurnaceLine("Queue " + queueIndex + " is NOT PURCHASED - needs to be acquired"));
                break;
            case IDLE_TEMP:
                logInfo(routineLogPrioritiseFurnaceLine("Queue " + queueIndex + " is IDLE_TEMP - detected by orange color"));
                break;
            case UNKNOWN:
                if (reportUnknown) {
                    logWarning(routineLogPrioritiseFurnaceLine(
                            "Queue " + queueIndex + " state is UNKNOWN - OCR did not complete to detect state"));
                } else {
                    logInfo(routineLogPrioritiseFurnaceLine(
                            "Queue " + queueIndex + " was not readable. Checking it again."));
                }
                break;
        }
    }

private QueueSnapshot inspectQueueState(AreaData queueArea) {
        try {
            ImageSearchResultData idle = templateSearchHelper.locatePattern(
                    MARCH_QUEUE_STATUS_IDLE,
                    SearchConfig.builder()
                            .withArea(queueArea)
                            .withThreshold(88)
                            .withMaxAttempts(1)
                            .build());
            if (idle.isFound()) {
                return new QueueSnapshot(QueueMood.IDLE, null);
            }

            OcrSettingsData[] settingsToTry = {
                    WHITE_SETTINGS,
                    WHITE_DAY_DURATION,
                    RED_SETTINGS,
                    ORANGE_SETTINGS,
            };

            for (OcrSettingsData ocrPreset : settingsToTry) {
                String ocrText = emuManager.readText(
                        EMULATOR_NUMBER,
                        queueArea.topLeft(),
                        queueArea.bottomRight(),
                        ocrPreset,
                        true).trim();

                logDebug(routineLogPrioritiseFurnaceLine("OCR result with ocrPreset " + ocrPreset.getClass().getSimpleName() + ": '" + ocrText + "'"));


                if (ocrText.toLowerCase().contains("idle")) {

                    if (ocrPreset == ORANGE_SETTINGS) {
                        logDebug(routineLogPrioritiseFurnaceLine("Orange 'idle' text detected - IDLE_TEMP"));
                        return new QueueSnapshot(QueueMood.IDLE_TEMP, null);
                    } else {
                        return new QueueSnapshot(QueueMood.IDLE, null);
                    }
                }


                if (ocrText.toLowerCase().contains("purchase") ||
                        ocrText.toLowerCase().contains("queue")) {
                    return new QueueSnapshot(QueueMood.NOT_PURCHASED, null);
                }


                Duration remaining = queueTimeRemaining(ocrText);
                if (remaining != null) {
                    return new QueueSnapshot(QueueMood.BUSY, remaining);
                }
                if (BuildingQueueTimer.looksLikeTimer(ocrText)) {
                    logInfo(routineLogPrioritiseFurnaceLine("Queue timer OCR '" + ocrText
                            + "' is not a complete countdown (missing day count?); not using it"));
                }
            }


            return new QueueSnapshot(QueueMood.UNKNOWN, null);

        } catch (Exception e) {
            CityUpgradeFlow.rethrowControlSignal(e);
            logError(routineLogPrioritiseFurnaceLine("Issue while OCR analysis: " + e.getMessage()));
            return new QueueSnapshot(QueueMood.UNKNOWN, null);
        }
    }

List<QueueReadout> inspectAllQueues() {
        List<QueueReadout> results = new ArrayList<>();

        try {


            emuManager.captureScreen(EMULATOR_NUMBER);

            int queueIndex = 1;
            for (AreaData queueArea : queues) {
                logInfo(routineLogPrioritiseFurnaceLine("Analyzing queue " + queueIndex));


                QueueSnapshot state = inspectQueueState(queueArea);


                QueueReadout result = new QueueReadout(
                        queueIndex, queueArea, state);
                results.add(result);


                logQueueStateFlow(queueIndex, state, false);

                queueIndex++;
            }


            List<QueueReadout> unknownResults = results.stream()
                    .filter(result -> result.state.status == QueueMood.UNKNOWN)
                    .collect(Collectors.toList());

            if (!unknownResults.isEmpty()) {
                logInfo(routineLogPrioritiseFurnaceLine("Detected " + unknownResults.size()
                        + " queue(s) with UNKNOWN status. Retrying with a new screenshot."));

                sleepTask(BuildingQueueTimer.REREAD_DELAY_MS);
                emuManager.captureScreen(EMULATOR_NUMBER);


                List<QueueReadout> updatedResults = new ArrayList<>();


                for (QueueReadout originalResult : results) {
                    if (originalResult.state.status == QueueMood.UNKNOWN) {


                        logInfo(routineLogPrioritiseFurnaceLine("Retrying analysis for queue " + originalResult.queueNumber));
                        QueueSnapshot newState = inspectQueueState(originalResult.queueArea);


                        QueueReadout newResult = new QueueReadout(
                                originalResult.queueNumber, originalResult.queueArea, newState);


                        updatedResults.add(newResult);


                        logInfo(routineLogPrioritiseFurnaceLine("Queue " + originalResult.queueNumber + " reanalyzed. New state: " + newState.status));
                        if (newState.status != QueueMood.UNKNOWN) {
                            logQueueStateFlow(originalResult.queueNumber, newState);
                        }
                    } else {


                        updatedResults.add(originalResult);
                    }
                }


                results = updatedResults;
            }
        } catch (Exception e) {
            CityUpgradeFlow.rethrowControlSignal(e);
            logError(routineLogPrioritiseFurnaceLine("Error analyzing construction queues: " + e.getMessage()));
        }

        return results;
    }
}
