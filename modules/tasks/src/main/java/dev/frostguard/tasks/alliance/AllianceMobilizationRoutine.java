package dev.frostguard.tasks.alliance;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.NavigationHelper.EventMenu;
import dev.frostguard.engine.helper.NavigationHelper.EventMenuOpenResult;
import dev.frostguard.engine.helper.SettledFrameScope;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.tasks.events.EventMenuRetryState;
import dev.frostguard.tasks.events.EventPeriodVisit;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AllianceMobilizationRoutine extends DelayedTask {

private static final class OcrSpec {

        static final Pattern ATTEMPTS_PATTERN = Pattern.compile("(\\d{1,2})\\s*/\\s*(\\d{0,3})");
    }

private static final class ScreenSpots {


        static final PointData ATTEMPTS_COUNTER_TOP_LEFT = new PointData(168, 528);
        static final PointData ATTEMPTS_COUNTER_BOTTOM_RIGHT = new PointData(235, 565);


        static final PointData REFRESH_BUTTON = new PointData(200, 805);
        static final PointData REFRESH_CONFIRM_BUTTON = new PointData(510, 790);
        static final PointData ACCEPT_BUTTON = new PointData(500, 805);
        static final PointData FREE_MISSION_CONFIRM = new PointData(340, 780);
        static final PointData BACK_BUTTON = new PointData(50, 50);


        static final PointData[] MONUMENT_CLICKS = {
                new PointData(366, 1014),
                new PointData(250, 870),
                new PointData(366, 1014),
                new PointData(154, 1002),
                new PointData(245, 483)
        };


        static final PointData FREE_MISSION_EXPECTED = new PointData(256, 527);

        static final AreaData EVENT_TAB_STRIP = AreaData.of(0, 90, 720, 190);
    }

private static final class SearchOffsets {

        static final int TASK_TYPE_MAX_DELTA_X = 150;
        static final int TASK_TYPE_MAX_DELTA_Y = 100;

        static final int SAME_SLOT_TOLERANCE = 60;


        static final int RUNNING_TASK_X = -50;
        // The timer bar sits about 168px below the badge; the card's lower edge near 204px also matches.
        static final int RUNNING_TASK_Y = 155;
        static final int RUNNING_TASK_WIDTH = 300;
        static final int RUNNING_TASK_HEIGHT = 30;


        static final int FREE_MISSION_TOLERANCE = 50;
    }

private static final class RoutineLimits {
        static final int MAX_NAVIGATION_ATTEMPTS = 3;
        static final int MAX_TEMPLATE_SEARCH_RESULTS_120 = 2;
        static final int MONUMENT_BACK_CLICKS_COUNT = 2;
    }

private static final class TimingPlan {
        static final int DEFAULT_COOLDOWN_SECONDS = 300;
        static final int MAX_REFRESH_COOLDOWN_SECONDS = 330;
        static final int COOLDOWN_READ_ATTEMPTS = 3;

        static final int LONG_COOLDOWN_SECONDS = 1800;

        static final int RESCHEDULE_BUFFER_SECONDS = 5;
        static final int RESCHEDULE_WAIT_HOURS = 1;
    }

private static final class MatchGates {
        static final int BONUS = 85;
        static final int TASK_TYPE = 85;
        static final int RUNNING = 85;
        static final int COMPLETED = 85;
        static final int FREE_MISSION = 90;
        static final int MONUMENTS = 94;
    }

private static final class DefaultsShape {
        static final boolean AUTO_ACCEPT = false;
        static final String REWARDS_PERCENTAGE = "Any";
        static final int MINIMUM_POINTS = 0;
        static final boolean TASK_TYPE_ENABLED = false;
    }

private boolean autoAcceptEnabled;

private String rewardsPercentage;

private int minimumPoints200;

private int minimumPoints120;

private final Map<TemplatesEnum, Boolean> enabledTaskTypes = new EnumMap<>(TemplatesEnum.class);

private int consecutiveNoMissionsCount = 0;

private int consecutiveOnlyRunningMissionCount = 0;

private final EventMenuRetryState menuRetry = new EventMenuRetryState();

public AllianceMobilizationRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

@Override
    protected void execute() {
        hydrateConfiguration();

        EventMenuOpenResult opened = navigateWithRetryFlow();
        if (opened != EventMenuOpenResult.REACHED) {
            respondToMenu(opened);
            return;
        }

        AttemptStatusShape attemptStatus = scanAttemptsCounter();
        if (!isKnown(attemptStatus) && selectMobilizationTabIfUnselected()) {
            attemptStatus = scanAttemptsCounter();
        }
        if (!isKnown(attemptStatus)) {
            MobilizationScreen.RankingsDisplay rankings = MobilizationScreen.rankingsDisplay(boardFrame());
            if (rankings != null) {
                waitOutRankingsDisplay(rankings, LocalDateTime.now());
                return;
            }
            sleepTask(1000);
            attemptStatus = scanAttemptsCounter();
        }

        if (!isKnown(attemptStatus)) {
            LocalDateTime retryAt = LocalDateTime.now().plusMinutes(5);
            String snapshot = diagnosticSnapshot("attempt-counter");
            logWarning(routineLogAllianceMobilizationLine("Attempt counter is unknown; skipping mission actions and retrying at "
                    + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + "."));
            reschedule(retryAt);
            return;
        }

        if (!validateAttemptsRemainingFlow(attemptStatus)) {
            return;
        }

        boolean rescheduleWasSet = seekAndProcessAllTasks();

        if (!rescheduleWasSet) {
            applyFallbackRescheduleFlow();
        }

    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

@Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

@Override
    protected boolean consumesStamina() {
        return false;
    }

private record AttemptStatusShape(int remaining, Integer total) {
    }

    private static boolean isKnown(AttemptStatusShape status) {
        return status != null && status.remaining() >= 0
                && (status.total() == null || status.total() > 0 && status.remaining() <= status.total());
    }

    /** The strip tap can land on a neighbouring event while the strip is still moving. */
    private boolean selectMobilizationTabIfUnselected() {
        ImageSearchResultData tab = templateSearchHelper.locatePattern(
                TemplatesEnum.ALLIANCE_MOBILIZATION_UNSELECTED_TAB,
                SearchConfig.builder()
                        .withThreshold(90)
                        .withMaxAttempts(1)
                        .withArea(ScreenSpots.EVENT_TAB_STRIP)
                        .build());
        if (tab == null || !tab.isFound()) {
            return false;
        }
        logInfo(routineLogAllianceMobilizationLine("Another event tab is open; selecting Alliance Mobilization at "
                + tab.getPoint()));
        tapInside(tab);
        sleepTask(2000);
        return true;
    }

    void waitOutRankingsDisplay(MobilizationScreen.RankingsDisplay rankings, LocalDateTime now) {
        boolean timed = rankings.secondsLeft() > 0;
        LocalDateTime nextCheck = timed
                ? now.plusSeconds(rankings.secondsLeft() + TimingPlan.RESCHEDULE_BUFFER_SECONDS)
                : GameTimeUtils.dailyResetTime();
        logInfo(routineLogAllianceMobilizationLine("Alliance Mobilization has ended and shows its rankings display; "
                + (timed ? "display ends in " + rankings.secondsLeft() + "s" : "display timer unread, using the daily reset fallback")
                + ". Next check at " + nextCheck.format(DATETIME_FORMATTER) + "."));
        reschedule(nextCheck);
    }

record TaskPassResult(boolean shouldStopProcessing, int shortestCooldown, boolean missionFound,
            boolean onlyRunningMission, boolean accepted) {
        TaskPassResult(boolean shouldStopProcessing, int shortestCooldown, boolean missionFound,
                boolean onlyRunningMission) {
            this(shouldStopProcessing, shortestCooldown, missionFound, onlyRunningMission, false);
        }
    }

    /** Icon templates in search order, each mapped to the task type it identifies. */
    static final Map<TemplatesEnum, TemplatesEnum> TASK_TYPE_ICONS = taskTypeIcons();

    static final Map<TemplatesEnum, ConfigurationKeyEnum> TASK_TYPE_KEYS = Map.ofEntries(
            Map.entry(TemplatesEnum.AM_BUILD_SPEEDUPS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BUILD_SPEEDUPS_BOOL),
            Map.entry(TemplatesEnum.AM_BUY_PACKAGE, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BUY_PACKAGE_BOOL),
            Map.entry(TemplatesEnum.AM_CHIEF_GEAR_CHARM, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_CHIEF_GEAR_CHARM_BOOL),
            Map.entry(TemplatesEnum.AM_CHIEF_GEAR_SCORE, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_CHIEF_GEAR_SCORE_BOOL),
            Map.entry(TemplatesEnum.AM_DEFEAT_BEASTS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_DEFEAT_BEASTS_BOOL),
            Map.entry(TemplatesEnum.AM_FIRE_CRYSTAL, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_FIRE_CRYSTAL_BOOL),
            Map.entry(TemplatesEnum.AM_GATHER_RESOURCES, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_GATHER_RESOURCES_BOOL),
            Map.entry(TemplatesEnum.AM_HERO_GEAR_STONE, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_HERO_GEAR_STONE_BOOL),
            Map.entry(TemplatesEnum.AM_MYTHIC_SHARD, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MYTHIC_SHARD_BOOL),
            Map.entry(TemplatesEnum.AM_RALLY, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_RALLY_BOOL),
            Map.entry(TemplatesEnum.AM_TRAIN_TROOPS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_TRAIN_TROOPS_BOOL),
            Map.entry(TemplatesEnum.AM_TRAINING_SPEEDUPS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_TRAINING_SPEEDUPS_BOOL),
            Map.entry(TemplatesEnum.AM_USE_GEMS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_USE_GEMS_BOOL),
            Map.entry(TemplatesEnum.AM_USE_SPEEDUPS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_USE_SPEEDUPS_BOOL),
            Map.entry(TemplatesEnum.AM_EXPERT_SKILL_SPEEDUPS,
                    ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_EXPERT_SKILL_SPEEDUPS_BOOL),
            Map.entry(TemplatesEnum.AM_EXPERT_SIGILS, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_EXPERT_SIGILS_BOOL),
            Map.entry(TemplatesEnum.AM_BOOKS_OF_KNOWLEDGE,
                    ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_BOOKS_OF_KNOWLEDGE_BOOL),
            Map.entry(TemplatesEnum.AM_PET_ADVANCEMENT, ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_PET_ADVANCEMENT_BOOL),
            Map.entry(TemplatesEnum.AM_ADVANCED_WILD_MARKS,
                    ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_ADVANCED_WILD_MARKS_BOOL));

    private static Map<TemplatesEnum, TemplatesEnum> taskTypeIcons() {
        Map<TemplatesEnum, TemplatesEnum> icons = new LinkedHashMap<>();
        for (TemplatesEnum type : List.of(
                TemplatesEnum.AM_TRAIN_TROOPS,
                TemplatesEnum.AM_RALLY,
                TemplatesEnum.AM_USE_GEMS,
                TemplatesEnum.AM_MYTHIC_SHARD,
                TemplatesEnum.AM_USE_SPEEDUPS,
                TemplatesEnum.AM_GATHER_RESOURCES,
                TemplatesEnum.AM_BUY_PACKAGE,
                TemplatesEnum.AM_BUILD_SPEEDUPS,
                TemplatesEnum.AM_DEFEAT_BEASTS,
                TemplatesEnum.AM_HERO_GEAR_STONE,
                TemplatesEnum.AM_EXPERT_SKILL_SPEEDUPS,
                TemplatesEnum.AM_EXPERT_SIGILS,
                TemplatesEnum.AM_BOOKS_OF_KNOWLEDGE,
                TemplatesEnum.AM_PET_ADVANCEMENT,
                TemplatesEnum.AM_ADVANCED_WILD_MARKS,
                TemplatesEnum.AM_TRAINING_SPEEDUPS,
                TemplatesEnum.AM_CHIEF_GEAR_CHARM,
                TemplatesEnum.AM_CHIEF_GEAR_SCORE,
                TemplatesEnum.AM_FIRE_CRYSTAL)) {
            icons.put(type, type);
        }
        // Current game versions draw these missions with different art.
        icons.put(TemplatesEnum.AM_CHIEF_GEAR_MATERIAL, TemplatesEnum.AM_CHIEF_GEAR_SCORE);
        icons.put(TemplatesEnum.AM_CHIEF_CHARM_MATERIAL, TemplatesEnum.AM_CHIEF_GEAR_CHARM);
        icons.put(TemplatesEnum.AM_FIRE_CRYSTAL_POINTS, TemplatesEnum.AM_FIRE_CRYSTAL);
        return Collections.unmodifiableMap(icons);
    }

    enum TaskDecision {
        REFRESH_BONUS_NOT_SELECTED,
        REFRESH_UNRECOGNIZED,
        REFRESH_DISABLED,
        REFRESH_LOW_POINTS,
        WAIT_FOR_RUNNING_TASK,
        ACCEPT,
        LEAVE_FOR_MANUAL_ACCEPT;

        boolean refreshes() {
            return switch (this) {
                case REFRESH_BONUS_NOT_SELECTED, REFRESH_UNRECOGNIZED, REFRESH_DISABLED, REFRESH_LOW_POINTS -> true;
                case WAIT_FOR_RUNNING_TASK, ACCEPT, LEAVE_FOR_MANUAL_ACCEPT -> false;
            };
        }
    }

    /**
     * An unrecognized task type is refreshed like a disabled one: the operator only opted into the types
     * the bot can name, and leaving it alone would hold the slot until the event ends.
     */
    static TaskDecision decideTask(TemplatesEnum taskType, boolean typeEnabled, int points, int minimumPoints,
            boolean bonusLevelSelected, boolean anyTaskRunning, boolean autoAccept) {
        if (!bonusLevelSelected) {
            return TaskDecision.REFRESH_BONUS_NOT_SELECTED;
        }
        if (taskType == null) {
            return TaskDecision.REFRESH_UNRECOGNIZED;
        }
        if (!typeEnabled) {
            return TaskDecision.REFRESH_DISABLED;
        }
        if (points < minimumPoints) {
            return TaskDecision.REFRESH_LOW_POINTS;
        }
        if (anyTaskRunning) {
            return TaskDecision.WAIT_FOR_RUNNING_TASK;
        }
        return autoAccept ? TaskDecision.ACCEPT : TaskDecision.LEAVE_FOR_MANUAL_ACCEPT;
    }

    static boolean isNearBonus(PointData bonusLocation, PointData iconLocation) {
        return Math.abs(iconLocation.getX() - bonusLocation.getX()) < SearchOffsets.TASK_TYPE_MAX_DELTA_X
                && Math.abs(iconLocation.getY() - bonusLocation.getY()) < SearchOffsets.TASK_TYPE_MAX_DELTA_Y;
    }

    /** The 200% badge scores about 0.84 against the 120% template, so a 120% hit on the 200% slot is ignored. */
    static boolean isSameSlot(PointData first, PointData second) {
        return Math.abs(first.getX() - second.getX()) < SearchOffsets.SAME_SLOT_TOLERANCE
                && Math.abs(first.getY() - second.getY()) < SearchOffsets.SAME_SLOT_TOLERANCE;
    }

    /**
     * The 120% slots are evaluated after the 200% slot unless the 200% task was just accepted. A refreshed,
     * unrecognized or running 200% task must not leave a mismatched 120% task unrefreshed.
     */
    static boolean shouldScan120Percent(boolean search120, boolean accepted200) {
        return search120 && !accepted200;
    }

private record TaskFilterPack(
            boolean search200,
            boolean search120,
            boolean accept200,
            boolean accept120) {
    }

private boolean inspectTaskAvailabilityTimersAndReschedule() {
        int timerSeconds = scanTaskAvailabilityTimers();

        if (timerSeconds > 0) {
            LocalDateTime nextRun = LocalDateTime.now().plusSeconds(timerSeconds + 10);

            reschedule(nextRun);
            logInfo(routineLogAllianceMobilizationLine("Next check in " + (timerSeconds / 60) + "min (task availability timer)"));
            return true;
        }

        return false;
    }

private String routineLogAllianceMobilizationLine(String note) {
        return "AllianceMobilizationRoutine | " + note;
    }

private void inspectAndCollectCompletedTasks() {
        logDebug(routineLogAllianceMobilizationLine("Inspecting for completed tasks to collect rewards..."));

        ImageSearchResultData completedResult = templateSearchHelper.locatePattern(
                TemplatesEnum.AM_COMPLETED,
                SearchConfig.builder()
                        .withThreshold(MatchGates.COMPLETED)
                        .withMaxAttempts(1)
                        .build());

        if (completedResult.isFound()) {
            logInfo(routineLogAllianceMobilizationLine("Completed task detected at " + completedResult.getPoint() + " - collecting rewards"));
            tapInside(completedResult);
            sleepTask(1500);

            logInfo(routineLogAllianceMobilizationLine("Rewards collected from completed task"));
        } else {
            logDebug(routineLogAllianceMobilizationLine("Zero completed tasks detected"));
        }
    }

private int scanRefreshCooldownFromMission(PointData bonusLocation) {
        MobilizationScreen.Side side = MobilizationScreen.Side.of(bonusLocation);
        sleepTask(500);
        for (int attempt = 1; attempt <= TimingPlan.COOLDOWN_READ_ATTEMPTS; attempt++) {
            int seconds = MobilizationScreen.cooldown(boardFrame(), side);
            if (isRefreshCooldown(seconds)) {
                logInfo(routineLogAllianceMobilizationLine("Cooldown from " + side + " mission: " + seconds + " seconds"));
                return seconds;
            }
            if (attempt < TimingPlan.COOLDOWN_READ_ATTEMPTS) {
                sleepTask(500);
            }
        }
        logWarning(routineLogAllianceMobilizationLine("Could not read cooldown time from " + side
                + " mission area; using the default 5 minute fallback; " + diagnosticSnapshot("refresh-cooldown") + "."));
        return TimingPlan.DEFAULT_COOLDOWN_SECONDS;
    }

    static boolean isRefreshCooldown(int seconds) {
        return seconds > 0 && seconds <= TimingPlan.MAX_REFRESH_COOLDOWN_SECONDS;
    }

    RawImageData boardFrame() {
        return SettledFrameScope.currentOrCapture(emuManager, EMULATOR_NUMBER);
    }

private void inspectAndUseAllianceMonuments() {
        logDebug(routineLogAllianceMobilizationLine("Inspecting for Alliance Monuments button..."));

        ImageSearchResultData monumentsResult = templateSearchHelper.locatePattern(
                TemplatesEnum.AM_ALLIANCE_MONUMENTS,
                SearchConfig.builder()
                        .withThreshold(MatchGates.MONUMENTS)
                        .withMaxAttempts(1)
                        .build());

        if (!monumentsResult.isFound()) {
            logDebug(routineLogAllianceMobilizationLine("Zero Alliance Monuments button detected"));
            return;
        }

        PointData location = monumentsResult.getPoint();
        logInfo(routineLogAllianceMobilizationLine("Alliance Monuments button detected at " + location + " - using it"));

        tapNear(location);
        sleepTask(1500);


        handleMonumentImageRecognition();


        for (int i = 0; i < ScreenSpots.MONUMENT_CLICKS.length; i++) {
            logInfo(routineLogAllianceMobilizationLine("Pressing monument position " + (i + 1) + "/" + ScreenSpots.MONUMENT_CLICKS.length + " at: " +
                    ScreenSpots.MONUMENT_CLICKS[i]));
            tapNear(ScreenSpots.MONUMENT_CLICKS[i]);
            sleepTask(i < 2 ? 1000 : 500);

        }


        for (int i = 1; i <= RoutineLimits.MONUMENT_BACK_CLICKS_COUNT; i++) {
            logInfo(routineLogAllianceMobilizationLine("Pressing back button (" + i + "/" + RoutineLimits.MONUMENT_BACK_CLICKS_COUNT + ") at: "
                    + ScreenSpots.BACK_BUTTON));
            tapNear(ScreenSpots.BACK_BUTTON);
            sleepTask(500);

        }

        logInfo(routineLogAllianceMobilizationLine("Alliance Monuments used finished cleanly"));
    }

private void handleMonumentImageRecognition() {


        TemplatesEnum[] monumentImages = {


        };


        if (monumentImages.length == 0) {
            return;
        }

        logInfo(routineLogAllianceMobilizationLine("Initiating monument image recognition loop..."));
        int clickCount = 0;
        boolean imageFound;

        do {
            imageFound = false;


            for (TemplatesEnum imageTemplate : monumentImages) {
                ImageSearchResultData imageResult = templateSearchHelper.locatePattern(
                        imageTemplate,
                        SearchConfig.builder()
                                .withThreshold(85)
                                .withMaxAttempts(1)
                                .build());

                if (imageResult.isFound()) {
                    imageFound = true;
                    clickCount++;
                    PointData imageLocation = imageResult.getPoint();

                    logInfo(routineLogAllianceMobilizationLine("Monument image detected (" + imageTemplate.name() + ") at " + imageLocation +
                            " - pressing (click #" + clickCount + ")"));


                    tapNear(imageLocation);
                    sleepTask(500);


                    logInfo(routineLogAllianceMobilizationLine("Second click on same position"));
                    tapNear(imageLocation);
                    sleepTask(500);


                    break;
                }
            }

            if (!imageFound) {
                logInfo(routineLogAllianceMobilizationLine("Zero additional monument images detected. Proceeding with fixed clicks. Total recognition clicks: " +
                        clickCount));
            }

        } while (imageFound);
    }

private TaskFilterPack determineTaskSearchFiltersFlow() {
        boolean accept200 = rewardsPercentage.equals("200%") ||
                rewardsPercentage.equals("Both") ||
                rewardsPercentage.equals("Any");

        boolean accept120 = rewardsPercentage.equals("120%") ||
                rewardsPercentage.equals("Both") ||
                rewardsPercentage.equals("Any");


        boolean search200 = accept200 || rewardsPercentage.equals("120%");
        boolean search120 = accept120 || rewardsPercentage.equals("200%");

        return new TaskFilterPack(search200, search120, accept200, accept120);
    }

private boolean validateAttemptsRemainingFlow(AttemptStatusShape attemptStatus) {
        if (attemptStatus != null) {
            String totalDisplay = attemptStatus.total() != null && attemptStatus.total() > 0
                    ? attemptStatus.total().toString()
                    : "?";
            logInfo(routineLogAllianceMobilizationLine("Detected attempts counter: " + attemptStatus.remaining() + "/" + totalDisplay));

            if (attemptStatus.remaining() <= 0) {
                LocalDateTime nextReset = GameTimeUtils.dailyResetTime();
                logInfo(routineLogAllianceMobilizationLine("Zero attempts remaining. Planning next run for next UTC reset at "
                        + nextReset.format(DATETIME_FORMATTER) + "."));
                reschedule(nextReset);
                return false;
            }
        } else {
            logWarning(routineLogAllianceMobilizationLine("Could not detect attempts counter."));
            return false;
        }
        return true;
    }

private TemplatesEnum detectTaskTypeNearBonusFlow(PointData bonusLocation) {
        logDebug(routineLogAllianceMobilizationLine("Detecting task type near bonus location: " + bonusLocation));
        SearchConfig slot = SearchConfig.builder()
                .withThreshold(MatchGates.TASK_TYPE)
                .withMaxAttempts(1)
                .withArea(taskIconArea(bonusLocation))
                .build();

        for (Map.Entry<TemplatesEnum, TemplatesEnum> icon : TASK_TYPE_ICONS.entrySet()) {
            ImageSearchResultData result = templateSearchHelper.locatePattern(icon.getKey(), slot);
            if (result != null && result.isFound() && isNearBonus(bonusLocation, result.getPoint())) {
                int deltaX = Math.abs(result.getPoint().getX() - bonusLocation.getX());
                int deltaY = Math.abs(result.getPoint().getY() - bonusLocation.getY());
                logInfo(routineLogAllianceMobilizationLine("Detected task type: " + icon.getValue().name() + " at "
                        + result.getPoint() + " (deltaX=" + deltaX + "px, deltaY=" + deltaY + "px)"));
                return icon.getValue();
            }
        }
        return null;
    }

    static AreaData taskIconArea(PointData bonusLocation) {
        return AreaData.of(Math.max(0, bonusLocation.getX() - 20), Math.max(0, bonusLocation.getY() - 20),
                Math.min(720, bonusLocation.getX() + 250), Math.min(1280, bonusLocation.getY() + 140));
    }

private void applyFallbackRescheduleFlow() {
        logInfo(routineLogAllianceMobilizationLine("Zero tasks processed. Inspecting again in " + (TimingPlan.DEFAULT_COOLDOWN_SECONDS / 60) + " minutes."));
        reschedule(LocalDateTime.now().plusSeconds(TimingPlan.DEFAULT_COOLDOWN_SECONDS));
    }

private int scanTaskAvailabilityTimers() {
        logDebug(routineLogAllianceMobilizationLine("Reading task availability timers from empty task slots..."));

        RawImageData frame = boardFrame();
        int leftTimerSeconds = MobilizationScreen.cooldown(frame, MobilizationScreen.Side.LEFT);
        int rightTimerSeconds = MobilizationScreen.cooldown(frame, MobilizationScreen.Side.RIGHT);

        if (leftTimerSeconds > 0 && rightTimerSeconds > 0) {
            int shortestTimer = Math.min(leftTimerSeconds, rightTimerSeconds);
            logInfo(routineLogAllianceMobilizationLine("Detected task availability timers - using shortest: " + shortestTimer + " seconds"));
            return shortestTimer;
        }

        if (leftTimerSeconds > 0) {
            logInfo(routineLogAllianceMobilizationLine("Detected left timer: " + leftTimerSeconds + " seconds"));
            return leftTimerSeconds;
        }

        if (rightTimerSeconds > 0) {
            logInfo(routineLogAllianceMobilizationLine("Detected right timer: " + rightTimerSeconds + " seconds"));
            return rightTimerSeconds;
        }

        logDebug(routineLogAllianceMobilizationLine("Zero task availability timers detected"));
        return 0;
    }

private EventMenuOpenResult reachAllianceMobilization() {
        logInfo(routineLogAllianceMobilizationLine("Moving to Alliance Mobilization..."));

        EventMenuOpenResult opened = navigationHelper.openEventMenu(EventMenu.ALLIANCE_MOBILIZATION);

        if (opened != EventMenuOpenResult.REACHED) {
            // A missing monthly tab is an inactive event. The caller skips until
            // the next UTC day, so that result must not pause the queue.
            if (opened == EventMenuOpenResult.PANEL_CLOSED) {
                logWarning(routineLogAllianceMobilizationLine("Could not navigate to Alliance Mobilization event"));
            }
            return opened;
        }

        sleepTask(2000);
        return opened;
    }

private void inspectAndUseFreeMission() {
        logDebug(routineLogAllianceMobilizationLine("Inspecting for free mission button..."));

        ImageSearchResultData freeMissionResult = templateSearchHelper.locatePattern(
                TemplatesEnum.AM_PLUS_1_FREE_MISSION,
                SearchConfig.builder()
                        .withThreshold(MatchGates.FREE_MISSION)
                        .withMaxAttempts(1)
                        .build());

        if (!freeMissionResult.isFound()) {
            logDebug(routineLogAllianceMobilizationLine("Zero free mission button detected"));
            return;
        }

        PointData location = freeMissionResult.getPoint();
        int deltaX = Math.abs(location.getX() - ScreenSpots.FREE_MISSION_EXPECTED.getX());
        int deltaY = Math.abs(location.getY() - ScreenSpots.FREE_MISSION_EXPECTED.getY());

        if (deltaX <= SearchOffsets.FREE_MISSION_TOLERANCE && deltaY <= SearchOffsets.FREE_MISSION_TOLERANCE) {
            logInfo(routineLogAllianceMobilizationLine("Free mission button detected at " + location + " (near expected position) - using it"));
            tapNear(location);
            sleepTask(1500);


            logInfo(routineLogAllianceMobilizationLine("Pressing confirm at: " + ScreenSpots.FREE_MISSION_CONFIRM));
            tapNear(ScreenSpots.FREE_MISSION_CONFIRM);
            sleepTask(1500);


            logInfo(routineLogAllianceMobilizationLine("Free mission used finished cleanly"));
        } else {
            logDebug(routineLogAllianceMobilizationLine("Free mission button detected at " + location +
                    " but too far from expected position " + ScreenSpots.FREE_MISSION_EXPECTED + ", skipping"));
        }
    }

private void deferForShortestCooldown(int shortestCooldownSeconds) {
        LocalDateTime nextRun = LocalDateTime.now()
                .plusSeconds(shortestCooldownSeconds + TimingPlan.RESCHEDULE_BUFFER_SECONDS);

        reschedule(nextRun);
        logInfo(routineLogAllianceMobilizationLine("Planning next run based on shortest cooldown: " + shortestCooldownSeconds + " seconds -> "
                + nextRun.format(DATETIME_FORMATTER)));
    }

private AttemptStatusShape decodeZeroAttemptsFormat(String normalized) {
        String condensed = normalized.replaceAll("\\s+", "");
        if (condensed.startsWith("0/")) {
            Integer total = null;
            String afterSlash = condensed.substring(2).replaceAll("[^0-9]", "");
            if (!afterSlash.isEmpty()) {
                total = Integer.parseInt(afterSlash);
            }
            return new AttemptStatusShape(0, total);
        }
        return null;
    }

protected void respondToMenu(EventMenuOpenResult opened) {
        if (opened == EventMenuOpenResult.REACHED) {
            menuRetry.found();
            return;
        }
        if (opened == EventMenuOpenResult.SEARCH_INCOMPLETE) {
            EventMenuRetryState.Choice choice = menuRetry.choose(LocalDateTime.now(), GameTimeUtils.dailyResetTime());
            logWarning(routineLogAllianceMobilizationLine(
                    "Events strip search for Alliance Mobilization was incomplete. "
                            + (choice.resting() ? "Next visit at " : "Retrying at ")
                            + choice.at().format(DATETIME_FORMATTER) + "; "
                            + diagnosticSnapshot("event-navigation") + "."));
            reschedule(choice.at());
            return;
        }
        if (opened == EventMenuOpenResult.PANEL_CLOSED) {
            LocalDateTime retryAt = EventPeriodVisit.retryAt(LocalDateTime.now());
            logWarning(routineLogAllianceMobilizationLine("Events panel did not open. Retrying at "
                    + retryAt.format(DATETIME_FORMATTER) + "; " + diagnosticSnapshot("event-panel") + "."));
            reschedule(retryAt);
            return;
        }

        // Monthly event: a missing tab is not a soft retry loop. Skip until next 00:00 UTC
        // so this profile yields the global emulator slot to the rest of the fleet.
        // An absent tab is an expected inactive state, so it is logged without a snapshot.
        menuRetry.found();
        LocalDateTime nextCheck = GameTimeUtils.dailyResetTime();
        logInfo(routineLogAllianceMobilizationLine(
                "Alliance Mobilization is not active; its tab was not on the Events strip after scrolling. "
                        + "Next check at " + nextCheck.format(DATETIME_FORMATTER) + "."));
        reschedule(nextCheck);
    }

protected String diagnosticSnapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "alliancemobilization", type, profile);
    }

private boolean seekAndProcessAllTasks() {
        logInfo(routineLogAllianceMobilizationLine("Scanning for tasks (Filter: " + rewardsPercentage +
                ", Min points 200%: " + minimumPoints200 +
                ", Min points 120%: " + minimumPoints120 +
                ", Auto-accept: " + autoAcceptEnabled + ")"));

        inspectAndCollectCompletedTasks();
        inspectAndUseFreeMission();

        TaskFilterPack filters = determineTaskSearchFiltersFlow();
        boolean anyTaskRunning = inspectForRunningTasks(filters);

        if (anyTaskRunning) {
            logInfo(routineLogAllianceMobilizationLine("A task is already running - only one task can run at a time"));
            logInfo(routineLogAllianceMobilizationLine("Other tasks will be refreshed to get better options"));
        }

        int shortestCooldownSeconds = Integer.MAX_VALUE;
        boolean rescheduleWasSet = false;
        boolean anyMissionFound = false;
        boolean anyAvailableMissionFound = false;
        boolean accepted200 = false;
        PointData bonus200Location = null;

        if (filters.search200) {
            ImageSearchResultData result200 = locate200PercentBonus();
            if (result200.isFound()) {
                bonus200Location = result200.getPoint();
            }
            TaskPassResult result = handle200PercentTask(
                    result200,
                    filters.accept200,
                    anyTaskRunning,
                    shortestCooldownSeconds);

            shortestCooldownSeconds = result.shortestCooldown;
            anyMissionFound = result.missionFound;
            anyAvailableMissionFound = result.missionFound && !result.onlyRunningMission;
            accepted200 = result.accepted;
            if (result.shouldStopProcessing) {
                return true;
            }
        }

        if (shouldScan120Percent(filters.search120, accepted200)) {
            TaskPassResult result = handle120PercentTasks(
                    filters.accept120,
                    anyTaskRunning,
                    shortestCooldownSeconds,
                    bonus200Location);

            shortestCooldownSeconds = result.shortestCooldown;
            if (result.missionFound) {
                anyMissionFound = true;
                anyAvailableMissionFound = anyAvailableMissionFound || !result.onlyRunningMission;
            }
            if (result.shouldStopProcessing) {
                return true;
            }
        }

        boolean onlyRunningMissions = anyMissionFound && !anyAvailableMissionFound;

        if (!anyMissionFound) {
            if (inspectTaskAvailabilityTimersAndReschedule()) {
                consecutiveNoMissionsCount = 0;
                inspectAndUseAllianceMonuments();
                return true;
            }
            consecutiveNoMissionsCount++;
            logInfo(routineLogAllianceMobilizationLine("Zero missions detected. Consecutive count: " + consecutiveNoMissionsCount + "/3"));

            if (consecutiveNoMissionsCount >= 3) {
                LocalDateTime retryAt = LocalDateTime.now().plusMinutes(5);
                String snapshot = TaskDiagnosticSnapshots.capture(
                        emuManager, EMULATOR_NUMBER, "alliancemobilization", "mission-scan-empty", profile);
                logWarning(routineLogAllianceMobilizationLine("No missions were detected in three scans; completion is unverified. "
                        + "Retrying at " + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + "."));
                reschedule(retryAt);
                return true;
            }
        } else {
            if (consecutiveNoMissionsCount > 0) {
                logDebug(routineLogAllianceMobilizationLine("Missions detected again - resetting consecutive no-mission counter"));
                consecutiveNoMissionsCount = 0;
            }
        }


        if (onlyRunningMissions) {
            consecutiveOnlyRunningMissionCount++;
            logInfo(routineLogAllianceMobilizationLine("Only running mission(s) detected. Consecutive count: " + consecutiveOnlyRunningMissionCount + "/3"));

            if (consecutiveOnlyRunningMissionCount >= 3) {
                logInfo(routineLogAllianceMobilizationLine("Only running missions detected for 3 consecutive runs - planning next run for 30 minutes"));
                reschedule(LocalDateTime.now().plusSeconds(TimingPlan.LONG_COOLDOWN_SECONDS));
                return true;
            }
        } else {
            if (consecutiveOnlyRunningMissionCount > 0) {
                logDebug(routineLogAllianceMobilizationLine("Available mission(s) detected again - resetting only-running-mission counter"));
                consecutiveOnlyRunningMissionCount = 0;
            }
        }

        if (shortestCooldownSeconds < Integer.MAX_VALUE) {
            deferForShortestCooldown(shortestCooldownSeconds);
            rescheduleWasSet = true;
        }

        if (!rescheduleWasSet && anyMissionFound) {
            rescheduleWasSet = inspectTaskAvailabilityTimersAndReschedule();
        }

        inspectAndUseAllianceMonuments();

        return rescheduleWasSet;
    }

private boolean inspectForRunningTasks(TaskFilterPack filters) {
        if (filters.search200) {
            ImageSearchResultData result200 = templateSearchHelper.locatePattern(
                    TemplatesEnum.AM_200_PERCENT,
                    SearchConfig.builder()
                            .withThreshold(MatchGates.BONUS)
                            .withMaxAttempts(1)
                            .build());

            if (result200.isFound() && hasTaskAlreadyRunning(result200.getPoint())) {
                logInfo(routineLogAllianceMobilizationLine("Task at 200% is already running"));
                return true;
            }
        }

        if (filters.search120) {
            List<ImageSearchResultData> results120 = templateSearchHelper.locateAllPatterns(
                    TemplatesEnum.AM_120_PERCENT,
                    SearchConfig.builder()
                            .withThreshold(MatchGates.BONUS)
                            .withMaxAttempts(3)
                            .withMaxResults(RoutineLimits.MAX_TEMPLATE_SEARCH_RESULTS_120)
                            .build());

            if (results120 != null && !results120.isEmpty()) {
                for (ImageSearchResultData result120 : results120) {
                    if (hasTaskAlreadyRunning(result120.getPoint())) {
                        logInfo(routineLogAllianceMobilizationLine("Task at 120% (" + result120.getPoint() + ") is already running"));
                        return true;
                    }
                }
            }
        }

        return false;
    }

private EventMenuOpenResult navigateWithRetryFlow() {
        EventMenuOpenResult last = EventMenuOpenResult.PANEL_CLOSED;
        for (int attempt = 1; attempt <= RoutineLimits.MAX_NAVIGATION_ATTEMPTS; attempt++) {
            logInfo(routineLogAllianceMobilizationLine("Navigation attempt " + attempt + "/" + RoutineLimits.MAX_NAVIGATION_ATTEMPTS));

            EventMenuOpenResult opened = reachAllianceMobilization();
            if (opened == EventMenuOpenResult.REACHED) {
                menuRetry.found();
                return opened;
            }
            // Missing monthly tab will not appear after more strip walks this session.
            if (opened != EventMenuOpenResult.PANEL_CLOSED) {
                return opened;
            }
            last = opened;

            if (attempt < RoutineLimits.MAX_NAVIGATION_ATTEMPTS) {
                logWarning(routineLogAllianceMobilizationLine("Navigation did not complete. Returning to home screen and retrying..."));
                restoreHomeScreen();
                sleepTask(2000);

            }
        }
        return last;
    }

private boolean hasTaskAlreadyRunning(PointData bonusLocation) {
        logDebug(routineLogAllianceMobilizationLine("Inspecting if task is already running near: " + bonusLocation));

        ImageSearchResultData barResult = templateSearchHelper.locatePattern(
                TemplatesEnum.AM_BAR_X,
                SearchConfig.builder()
                        .withThreshold(MatchGates.RUNNING)
                        .withMaxAttempts(1)
                        .withDelay(100L)
                        .withArea(runningBarArea(bonusLocation))
                        .build());

        if (barResult.isFound()) {
            logInfo(routineLogAllianceMobilizationLine("Timer bar detected at " + barResult.getPoint() + " - task is already running"));
            return true;
        }

        logDebug(routineLogAllianceMobilizationLine("Zero timer bar detected - task is available"));
        return false;
    }

    static AreaData runningBarArea(PointData bonusLocation) {
        int left = bonusLocation.getX() + SearchOffsets.RUNNING_TASK_X;
        int top = bonusLocation.getY() + SearchOffsets.RUNNING_TASK_Y;
        return AreaData.of(left, top, left + SearchOffsets.RUNNING_TASK_WIDTH, top + SearchOffsets.RUNNING_TASK_HEIGHT);
    }

private TaskPassResult handle120PercentTasks(
            boolean shouldAccept,
            boolean anyTaskRunning,
            int currentShortestCooldown,
            PointData bonus200Location) {

        logDebug(routineLogAllianceMobilizationLine("Scanning for 120% bonus tasks (max 2 positions)..."));

        List<ImageSearchResultData> results120 = templateSearchHelper.locateAllPatterns(
                TemplatesEnum.AM_120_PERCENT,
                SearchConfig.builder()
                        .withThreshold(MatchGates.BONUS)
                        .withMaxAttempts(3)
                        .withMaxResults(RoutineLimits.MAX_TEMPLATE_SEARCH_RESULTS_120)
                        .build());

        if (results120 != null && bonus200Location != null) {
            results120 = results120.stream()
                    .filter(hit -> !isSameSlot(bonus200Location, hit.getPoint()))
                    .toList();
        }

        if (results120 == null || results120.isEmpty()) {
            logDebug(routineLogAllianceMobilizationLine("Zero 120% bonus tasks detected"));
            return new TaskPassResult(false, currentShortestCooldown, false, false);
        }

        logInfo(routineLogAllianceMobilizationLine("Detected " + results120.size() + " x 120% bonus task(s)"));

        int shortestCooldown = currentShortestCooldown;
        boolean anyMissionFound = false;
        boolean anyAvailableMissionFound = false;

        for (ImageSearchResultData result120 : results120) {
            if (hasTaskAlreadyRunning(result120.getPoint())) {
                logInfo(routineLogAllianceMobilizationLine("Task at 120% (" + result120.getPoint() + ") is already running - skipping this one"));
                anyMissionFound = true;

                continue;

            }

            TaskPassResult result = handleIndividualTask(
                    result120.getPoint(),
                    shouldAccept,
                    anyTaskRunning,
                    minimumPoints120,
                    shortestCooldown,
                    "120%");

            shortestCooldown = result.shortestCooldown;
            anyMissionFound = anyMissionFound || result.missionFound;
            anyAvailableMissionFound = anyAvailableMissionFound || !result.onlyRunningMission;

            if (result.shouldStopProcessing) {
                return new TaskPassResult(result.shouldStopProcessing, result.shortestCooldown, true, false);


            }
        }


        boolean onlyRunningMission = anyMissionFound && !anyAvailableMissionFound;
        return new TaskPassResult(false, shortestCooldown, anyMissionFound, onlyRunningMission);
    }

private AttemptStatusShape decodeAttemptsFromOCR(String ocrResult) {
        if (ocrResult == null || ocrResult.trim().isEmpty()) {
            return null;
        }

        String normalized = normalizeOCRTextFlow(ocrResult);

        Matcher matcher = OcrSpec.ATTEMPTS_PATTERN.matcher(normalized);
        if (matcher.find()) {
            int remaining = Integer.parseInt(matcher.group(1));
            Integer total = decodeTotalAttempts(matcher.group(2));


            if (total != null && total == 0) {
                logDebug(routineLogAllianceMobilizationLine("OcrSpec attempts counter returned total=0, treating as invalid"));
                return null;
            }
            return new AttemptStatusShape(remaining, total);
        }

        return decodeZeroAttemptsFormat(normalized);
    }

private boolean resolveConfigBoolean(ConfigurationKeyEnum key, boolean defaultValue) {
        Boolean value = profile.getConfig(key, Boolean.class);
        return (value != null) ? value : defaultValue;
    }

private String normalizeOCRTextFlow(String text) {
        return text
                .replace('O', '0')
                .replace('o', '0')
                .replace('I', '1')
                .replace('l', '1')
                .replace('|', '1')
                .replaceAll("[^0-9/]+", " ")
                .trim();
    }

private TaskPassResult makeTaskDecisionFlow(
            PointData bonusLocation,
            TemplatesEnum taskType,
            boolean hasTaskTypeEnabled,
            int detectedPoints,
            int minimumPoints,
            boolean shouldAcceptBonusLevel,
            boolean anyTaskRunning,
            int currentShortestCooldown,
            String bonusPercentage) {

        String typeName = taskType == null ? "UNRECOGNIZED" : taskType.name();
        logInfo(routineLogAllianceMobilizationLine("Detected: " + typeName + " (" + detectedPoints + "pts, " + bonusPercentage +
                ", enabled: " + hasTaskTypeEnabled + ")"));

        TaskDecision decision = decideTask(taskType, hasTaskTypeEnabled, detectedPoints, minimumPoints,
                shouldAcceptBonusLevel, anyTaskRunning, autoAcceptEnabled);

        if (decision.refreshes()) {
            String reason = switch (decision) {
                case REFRESH_BONUS_NOT_SELECTED -> "bonus level " + bonusPercentage + " not selected in filter";
                case REFRESH_UNRECOGNIZED -> "task type not recognized";
                case REFRESH_DISABLED -> "mission disabled";
                case REFRESH_LOW_POINTS -> "low points: " + detectedPoints + " < " + minimumPoints;
                default -> decision.name();
            };
            logInfo(routineLogAllianceMobilizationLine("Refreshing (" + reason + ")"));
            int cooldown = pressAndRefreshTask(bonusLocation);
            int newShortest = Math.min(cooldown, currentShortestCooldown);
            return new TaskPassResult(false, newShortest, true, false);
        }

        if (decision == TaskDecision.WAIT_FOR_RUNNING_TASK) {
            logInfo(routineLogAllianceMobilizationLine("Waiting 1h (task good but another task running)"));
            LocalDateTime nextRun = LocalDateTime.now().plusHours(TimingPlan.RESCHEDULE_WAIT_HOURS);
            reschedule(nextRun);
            return new TaskPassResult(true, 0, true, false);
        }

        if (decision == TaskDecision.ACCEPT) {
            logInfo(routineLogAllianceMobilizationLine("Accepting task"));
            pressAndAcceptTask(bonusLocation);
            return new TaskPassResult(false, currentShortestCooldown, true, false, true);
        }

        logInfo(routineLogAllianceMobilizationLine("Skipping (auto-accept disabled - user will accept manually)"));
        return new TaskPassResult(false, currentShortestCooldown, true, false);
    }

private void hydrateTaskTypeFlags() {
        for (Map.Entry<TemplatesEnum, ConfigurationKeyEnum> entry : TASK_TYPE_KEYS.entrySet()) {
            enabledTaskTypes.put(entry.getKey(), resolveConfigBoolean(entry.getValue(), DefaultsShape.TASK_TYPE_ENABLED));
        }
    }

private void hydrateConfiguration() {
        this.autoAcceptEnabled = resolveConfigBoolean(
                ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_AUTO_ACCEPT_BOOL,
                DefaultsShape.AUTO_ACCEPT);

        this.rewardsPercentage = resolveConfigString(
                ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_REWARDS_PERCENTAGE_STRING,
                DefaultsShape.REWARDS_PERCENTAGE);


        this.minimumPoints200 = resolveConfigInt(
                ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MINIMUM_POINTS_200_INT,
                DefaultsShape.MINIMUM_POINTS);

        this.minimumPoints120 = resolveConfigInt(
                ConfigurationKeyEnum.ALLIANCE_MOBILIZATION_MINIMUM_POINTS_120_INT,
                DefaultsShape.MINIMUM_POINTS);


        hydrateTaskTypeFlags();

        logDebug(routineLogAllianceMobilizationLine(String.format(
                "Configuration loaded - Auto-accept: %s, Filter: %s, Min 200%%: %d, Min 120%%: %d",
                autoAcceptEnabled, rewardsPercentage, minimumPoints200, minimumPoints120)));
    }

TaskPassResult handleIndividualTask(
            PointData bonusLocation,
            boolean shouldAcceptBonusLevel,
            boolean anyTaskRunning,
            int minimumPoints,
            int currentShortestCooldown,
            String bonusPercentage) {

        RawImageData frame = boardFrame();
        int detectedPoints = MobilizationScreen.points(frame, bonusLocation);

        if (detectedPoints < 0) {
            if (MobilizationScreen.isOverdue(frame, bonusLocation)) {
                logInfo(routineLogAllianceMobilizationLine(bonusPercentage + " mission at " + bonusLocation
                        + " is overdue; leaving it and continuing with the other slot."));
                return new TaskPassResult(false, currentShortestCooldown, true, true);
            }
            sleepTask(500);
            detectedPoints = MobilizationScreen.points(boardFrame(), bonusLocation);
        }

        if (detectedPoints < 0) {
            LocalDateTime retryAt = LocalDateTime.now().plusMinutes(5);
            String snapshot = diagnosticSnapshot("points-ocr");
            logWarning(routineLogAllianceMobilizationLine("Points for " + bonusPercentage
                    + " task are unknown; stopping mission actions and retrying at "
                    + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + "."));
            reschedule(retryAt);
            return new TaskPassResult(true, currentShortestCooldown, true, false);
        }
        logInfo(routineLogAllianceMobilizationLine("Detected points on overview: " + detectedPoints));

        TemplatesEnum taskType = detectTaskTypeNearBonusFlow(bonusLocation);

        boolean isEnabled = false;
        if (taskType == null) {
            String snapshot = diagnosticSnapshot("unrecognized-task-type");
            logInfo(routineLogAllianceMobilizationLine("Task type not recognized at " + bonusLocation + "; " + snapshot + "."));
        } else {
            logInfo(routineLogAllianceMobilizationLine("Task type detected: " + taskType.name()));
            isEnabled = hasTaskTypeEnabled(taskType);
        }

        return makeTaskDecisionFlow(
                bonusLocation,
                taskType,
                isEnabled,
                detectedPoints,
                minimumPoints,
                shouldAcceptBonusLevel,
                anyTaskRunning,
                currentShortestCooldown,
                bonusPercentage);
    }

private ImageSearchResultData locate200PercentBonus() {
        logDebug(routineLogAllianceMobilizationLine("Scanning for 200% bonus task..."));
        return templateSearchHelper.locatePattern(
                TemplatesEnum.AM_200_PERCENT,
                SearchConfig.builder()
                        .withThreshold(MatchGates.BONUS)
                        .withMaxAttempts(1)
                        .build());
    }

private TaskPassResult handle200PercentTask(
            ImageSearchResultData result200,
            boolean shouldAccept,
            boolean anyTaskRunning,
            int currentShortestCooldown) {

        if (!result200.isFound()) {
            logDebug(routineLogAllianceMobilizationLine("Zero 200% bonus task detected"));
            return new TaskPassResult(false, currentShortestCooldown, false, false);
        }

        if (hasTaskAlreadyRunning(result200.getPoint())) {
            logInfo(routineLogAllianceMobilizationLine("Task at 200% is already running - skipping this one"));
            return new TaskPassResult(false, currentShortestCooldown, true, true);


        }

        return handleIndividualTask(
                result200.getPoint(),
                shouldAccept,
                anyTaskRunning,
                minimumPoints200,
                currentShortestCooldown,
                "200%");
    }

private AttemptStatusShape scanAttemptsCounter() {
        String ocrResult = stringHelper.attemptRecognition(
                ScreenSpots.ATTEMPTS_COUNTER_TOP_LEFT,
                ScreenSpots.ATTEMPTS_COUNTER_BOTTOM_RIGHT,
                1,
                300L,
                null,
                s -> !s.isEmpty(),
                s -> s);

        logDebug(routineLogAllianceMobilizationLine("Attempts counter OcrSpec result: '" + ocrResult + "'"));

        try {
            return decodeAttemptsFromOCR(ocrResult);
        } catch (NumberFormatException malformed) {
            logDebug(routineLogAllianceMobilizationLine("Attempts counter OCR exceeded the supported numeric range."));
            return null;
        }
    }

private String resolveConfigString(ConfigurationKeyEnum key, String defaultValue) {
        String value = profile.getConfig(key, String.class);
        return (value != null && !value.trim().isEmpty()) ? value : defaultValue;
    }

private int pressAndRefreshTask(PointData bonusLocation) {
        tapNear(bonusLocation);
        sleepTask(2000);


        tapNear(ScreenSpots.REFRESH_BUTTON);
        sleepTask(1500);


        tapNear(ScreenSpots.REFRESH_CONFIRM_BUTTON);
        sleepTask(1500);


        int cooldownSeconds = scanRefreshCooldownFromMission(bonusLocation);

        logInfo(routineLogAllianceMobilizationLine("Cooldown: " + cooldownSeconds + "s"));
        return cooldownSeconds;
    }

private Integer decodeTotalAttempts(String totalGroup) {
        if (totalGroup != null && !totalGroup.isEmpty()) {
            return Integer.parseInt(totalGroup);
        }
        return null;
    }

private void pressAndAcceptTask(PointData bonusLocation) {
        tapNear(bonusLocation);
        sleepTask(2000);


        tapNear(ScreenSpots.ACCEPT_BUTTON);
        sleepTask(1500);

    }

private boolean hasTaskTypeEnabled(TemplatesEnum taskType) {
        logDebug(routineLogAllianceMobilizationLine("Inspecting if task type is enabled: " + taskType.name()));
        return enabledTaskTypes.getOrDefault(taskType, false);
    }

private void restoreHomeScreen() {
        try {
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        } catch (Exception e) {
            TaskControlSignals.rethrowControlSignal(e);
            logWarning(routineLogAllianceMobilizationLine("Could not return to home screen: " + e.getMessage()));
        }
    }

private int resolveConfigInt(ConfigurationKeyEnum key, int defaultValue) {
        Integer value = profile.getConfig(key, Integer.class);
        return (value != null) ? value : defaultValue;
    }
}
