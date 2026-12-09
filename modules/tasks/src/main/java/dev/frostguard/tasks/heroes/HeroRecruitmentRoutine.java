package dev.frostguard.tasks.heroes;

import dev.frostguard.vision.color.PixelStats;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;

import java.awt.image.BufferedImage;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.helper.TemplateSearchHelper;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Task responsible for managing hero recruitment rewards.
 * 
 * <p>
 * This task handles two types of hero recruitment:
 * <ul>
 * <li><b>Advanced Recruitment:</b> Resets daily at game reset time</li>
 * <li><b>Epic Recruitment:</b> Resets after a certain duration from last
 * claim</li>
 * </ul>
 * 
 * <p>
 * <b>Task Flow:</b>
 * <ol>
 * <li>Navigate to hero recruitment interface</li>
 * <li>Check and claim advanced recruitment if available</li>
 * <li>Dismiss the rewards screen once, then read the timer</li>
 * <li>Extract next advanced recruitment time (capped at game reset)</li>
 * <li>Check and claim epic recruitment if available</li>
 * <li>Extract next epic recruitment time</li>
 * <li>Reschedule to earliest of the two times</li>
 * </ol>
 * 
 * <p>
 * <b>Scheduling Strategy:</b>
 * Advanced recruitment is capped at game reset (won't schedule beyond daily
 * reset),
 * while epic recruitment can schedule beyond reset based on its own timer.
 * The task runs at whichever time comes first.
 */
public class HeroRecruitmentRoutine extends DelayedTask {

    // ===============================
    // CONSTANTS
    // ===============================

    /** Retry delay when OCR or navigation fails (minutes) */
    private static final int OCR_FAILURE_RETRY_MINUTES = 5;

    /** Maximum OCR retry attempts for time extraction */
    private static final int MAX_OCR_RETRIES = 3;

    /** Delay between OCR retry attempts (milliseconds) */
    private static final long OCR_RETRY_DELAY_MS = 200L;

    // Navigation coordinates
    private static final PointData NAV_TAP_1_MIN = new PointData(160, 1190);
    private static final PointData NAV_TAP_1_MAX = new PointData(217, 1250);
    private static final PointData NAV_TAP_2_MIN = new PointData(400, 1190);
    private static final PointData NAV_TAP_2_MAX = new PointData(660, 1250);

    // Advanced recruitment coordinates
    private static final PointData ADVANCED_SEARCH_MIN = new PointData(40, 800);
    private static final PointData ADVANCED_SEARCH_MAX = new PointData(340, 1100);
    private static final PointData ADVANCED_CLAIM_MIN = new PointData(80, 827);
    private static final PointData ADVANCED_CLAIM_MAX = new PointData(315, 875);
    private static final PointData ADVANCED_OCR_TOP_LEFT = new PointData(40, 770);
    private static final PointData ADVANCED_OCR_BOTTOM_RIGHT = new PointData(350, 810);

    // Epic recruitment coordinates
    private static final PointData EPIC_SEARCH_MIN = new PointData(40, 1160);
    private static final PointData EPIC_SEARCH_MAX = new PointData(340, 1255);
    private static final PointData EPIC_CLAIM_MIN = new PointData(70, 1180);
    private static final PointData EPIC_CLAIM_MAX = new PointData(315, 1230);
    // Measured 13 Nov 2026: (50, 1128)-(323, 1165) read "Next free: 1d 23:26:09".
    private static final PointData EPIC_OCR_TOP_LEFT = new PointData(50, 1120);
    private static final PointData EPIC_OCR_BOTTOM_RIGHT = new PointData(340, 1170);
    private static final AreaData POINTS_CHEST = AreaData.of(578, 390, 712, 530);
    private static final AreaData POINTS_CHEST_BADGE = AreaData.of(630, 385, 705, 455);
    private static final PointData POINTS_CHEST_TAP = new PointData(645, 455);

    // ===============================
    // FIELDS
    // ===============================

    /** Helper for flexible OCR-based time recognition */
    private final ResilientOcrExecutor<Duration> timeHelper;

    /** Set when a rewards overlay is still covering the recruitment timers. */
    private boolean rewardOverlayStillOpen;

    // ===============================
    // CONSTRUCTOR
    // ===============================

    /**
     * Constructs a new HeroRecruitmentRoutine.
     * 
     * @param profile     The game profile this task operates on
     * @param tpDailyTask The task type enum from the daily task registry
     */
    public HeroRecruitmentRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
        this.timeHelper = new ResilientOcrExecutor<>(provider);
    }

    // ===============================
    // MAIN EXECUTION
    // ===============================

    /**
     * Main execution method for the hero recruitment task.
     * 
     * <p>
     * <b>Execution Flow:</b>
     * <ol>
     * <li>Navigate to hero recruitment interface</li>
     * <li>Process advanced recruitment (claim + extract time)</li>
     * <li>Process epic recruitment (claim + extract time)</li>
     * <li>Calculate next execution time (earliest of both)</li>
     * <li>Reschedule task</li>
     * </ol>
     * 
     * <p>
     * OCR failures trigger retry in {@value #OCR_FAILURE_RETRY_MINUTES} minutes.
     * Navigation is handled automatically by DelayedTask framework after execution.
     */
    @Override
    protected void execute() {
        // A stuck overlay flag from an earlier visit was forcing every later
        // check back to now+1 minute even after Advanced OCR read 17:00.
        rewardOverlayStillOpen = false;

        navigateToHeroRecruitment();
        claimPointsChestIfActive();

        LocalDateTime advancedTime = processAdvancedRecruitment();
        LocalDateTime epicTime = processEpicRecruitment();

        LocalDateTime nextExecution = calculateNextExecution(advancedTime, epicTime);

        logInfo("Next hero recruitment check scheduled for: " + nextExecution.format(DATETIME_FORMATTER));
        reschedule(nextExecution);
    }

    // ===============================
    // NAVIGATION
    // ===============================

    /**
     * Navigates to the hero recruitment interface.
     * 
     * <p>
     * Performs two sequential taps to open the hero recruitment menu.
     * The framework will handle returning to home screen after task completion.
     */
    private void navigateToHeroRecruitment() {
        logInfo("Navigating to hero recruitment interface");

        tapInside(NAV_TAP_1_MIN, NAV_TAP_1_MAX);
        sleepTask(500); // Wait for first menu to open

        tapInside(NAV_TAP_2_MIN, NAV_TAP_2_MAX);
        sleepTask(500); // Wait for hero recruitment interface to load
    }

    // ===============================
    // RECRUITMENT PROCESSING
    // ===============================

    /**
     * Processes advanced recruitment rewards and extracts next availability time.
     * 
     * <p>
     * Advanced recruitment resets daily at game reset time, so the extracted
     * time is capped at the next game reset to avoid scheduling beyond it.
     * 
     * @return Next advanced recruitment time (capped at game reset), or game reset
     *         if extraction fails
     */
    private LocalDateTime processAdvancedRecruitment() {
        logInfo("Processing advanced recruitment");

        RecruitmentResult result = processRecruitmentType(
                "Advanced",
                ADVANCED_SEARCH_MIN,
                ADVANCED_SEARCH_MAX,
                ADVANCED_CLAIM_MIN,
                ADVANCED_CLAIM_MAX,
                ADVANCED_OCR_TOP_LEFT,
                ADVANCED_OCR_BOTTOM_RIGHT);

        LocalDateTime nextTime = result.nextTime();
        return nextTime == null ? null : capAtGameReset(nextTime);
    }

    /**
     * Processes epic recruitment rewards and extracts next availability time.
     * 
     * <p>
     * Epic recruitment resets after a certain duration from last claim,
     * so it's not capped at game reset and can schedule into the next day.
     * 
     * @return Next epic recruitment time, or retry time if extraction fails
     */
    private LocalDateTime processEpicRecruitment() {
        if (rewardOverlayStillOpen) {
            logInfo("Skipping epic recruitment while the rewards overlay is still open.");
            return null;
        }
        logInfo("Processing epic recruitment");

        RecruitmentResult result = processRecruitmentType(
                "Epic",
                EPIC_SEARCH_MIN,
                EPIC_SEARCH_MAX,
                EPIC_CLAIM_MIN,
                EPIC_CLAIM_MAX,
                EPIC_OCR_TOP_LEFT,
                EPIC_OCR_BOTTOM_RIGHT);

        return result.nextTime();
    }

    /**
     * Processes a recruitment type (generic method for both advanced and epic).
     * 
     * <p>
     * <b>Process Flow:</b>
     * <ol>
     * <li>Search for claim button in specified region</li>
     * <li>If found, claim the reward</li>
     * <li>Extract next availability time via OCR</li>
     * <li>Return result with next time or fallback</li>
     * </ol>
     * 
     * @param type           Recruitment type name for logging
     * @param searchMin      Top-left corner of claim button search region
     * @param searchMax      Bottom-right corner of claim button search region
     * @param claimMin       Top-left corner of claim button tap region
     * @param claimMax       Bottom-right corner of claim button tap region
     * @param ocrTopLeft     Top-left corner of time OCR region
     * @param ocrBottomRight Bottom-right corner of time OCR region
     * @return RecruitmentResult containing next time or fallback
     */
    private RecruitmentResult processRecruitmentType(
            String type,
            PointData searchMin,
            PointData searchMax,
            PointData claimMin,
            PointData claimMax,
            PointData ocrTopLeft,
            PointData ocrBottomRight) {

        if (!checkAndClaimRecruitment(type, searchMin, searchMax, claimMin, claimMax)) {
            // Only this chest is blocked. Null lets the other chest's timer win.
            return new RecruitmentResult(null, false);
        }
        LocalDateTime nextTime = extractNextRecruitmentTime(type, ocrTopLeft, ocrBottomRight);

        if (nextTime != null) {
            return new RecruitmentResult(nextTime, true);
        }
        logWarning(type + " recruitment time extraction failed.");
        return new RecruitmentResult(null, false);
    }

    /**
     * Checks for and claims recruitment reward if available.
     * 
     * @param type      Recruitment type name for logging
     * @param searchMin Top-left corner of search region
     * @param searchMax Bottom-right corner of search region
     * @param claimMin  Top-left corner of claim tap region
     * @param claimMax  Bottom-right corner of claim tap region
     * @return false when the rewards overlay is still covering Next free
     */
    private boolean checkAndClaimRecruitment(
            String type,
            PointData searchMin,
            PointData searchMax,
            PointData claimMin,
            PointData claimMax) {

        ImageSearchResultData claimResult = templateSearchHelper.locatePattern(
                TemplatesEnum.HERO_RECRUIT_CLAIM,
                TemplateSearchHelper.SearchConfig.builder()
                        .withMaxAttempts(1)
                        .withThreshold(95)
                        .withDelay(300L)
                        .withCoordinates(searchMin, searchMax)
                        .build());

        if (!claimResult.isFound()) {
            logInfo(type + " recruitment reward not available yet.");
            return true;
        }
        logInfo(type + " recruitment reward available. Claiming now.");
        tapInside(claimMin, claimMax);
        dismissClaimedReward();
        if (rewardOverlayVisible()) {
            rewardOverlayStillOpen = true;
            logInfo(type + " recruitment reward screen stayed open. Keeping any timer already read.");
            return false;
        }
        return true;
    }

    /**
     * The chest animation, then the rewards overlay, cover Next free. The exit
     * tap is the "Tap anywhere to exit" line under Recruit once. The timer is
     * read only after that overlay is gone.
     */
    private void dismissClaimedReward() {
        sleepTask(800);
        logInfo("Dismissing the recruitment reward screen.");
        for (int attempt = 1; attempt <= 4; attempt++) {
            tapRewardExit();
            if (!rewardOverlayVisible()) {
                return;
            }
            logInfo("Rewards overlay still open after dismiss tap " + attempt + ".");
        }
    }

    private void claimPointsChestIfActive() {
        try {
            BufferedImage image = ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER));
            int red = PixelStats.count(image, POINTS_CHEST_BADGE, rgb -> {
                int redChannel = (rgb >> 16) & 0xff;
                int green = (rgb >> 8) & 0xff;
                int blue = rgb & 0xff;
                return redChannel > 180 && redChannel > green + 60 && redChannel > blue + 60;
            });
            if (red < 30) {
                logInfo("Points chest has no ready badge.");
                return;
            }
            logInfo("Points chest is ready. Claiming it.");
            tapNear(POINTS_CHEST_TAP);
            sleepTask(800);
            tapRewardExit();
            sleepTask(700);
        } catch (RuntimeException ex) {
            logInfo("Points chest could not be read.");
        }
    }

    private boolean waitForRewardOverlay() {
        for (int attempt = 0; attempt < 12; attempt++) {
            sleepTask(500);
            if (rewardOverlayVisible()) {
                return true;
            }
        }
        return false;
    }

    private void tapRewardExit() {
        tapInside(HeroRecruitmentReward.DISMISS.topLeft(), HeroRecruitmentReward.DISMISS.bottomRight());
        sleepTask(700);
    }

    private boolean rewardOverlayVisible() {
        try {
            return HeroRecruitmentReward.overlayVisible(
                    ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER)));
        } catch (RuntimeException ex) {
            return false;
        }
    }

    /**
     * Extracts the next recruitment time from the UI via OCR.
     * 
     * <p>
     * Uses {@link ResilientOcrExecutor} for robust OCR with validation
     * and retry logic. Attempts up to {@value #MAX_OCR_RETRIES} times.
     * 
     * @param type        Recruitment type name for logging
     * @param topLeft     Top-left corner of OCR region
     * @param bottomRight Bottom-right corner of OCR region
     * @return Next recruitment time, or null if extraction failed
     */
    private LocalDateTime extractNextRecruitmentTime(
            String type,
            PointData topLeft,
            PointData bottomRight) {

        logInfo("Extracting " + type + " recruitment next availability time");

        Duration nextTime = timeHelper.attemptRecognition(
                topLeft,
                bottomRight,
                MAX_OCR_RETRIES,
                OCR_RETRY_DELAY_MS,
                OcrSettingsData.assembler()
                        .charWhitelist("0123456789d")
                        .build(),
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);

        if (nextTime != null) {
            LocalDateTime nextClaimTime = LocalDateTime.now().plus(nextTime);
            logInfo(type + " recruitment next time: " + nextClaimTime.format(DATETIME_FORMATTER));
            return nextClaimTime;
        } else {
            logWarning("Failed to extract " + type + " recruitment time after " +
                    MAX_OCR_RETRIES + " attempts");
            return null;
        }
    }

    // ===============================
    // SCHEDULING LOGIC
    // ===============================

    /**
     * Calculates the next execution time based on both recruitment times.
     * 
     * <p>
     * Returns the earliest of the two recruitment times to ensure
     * we don't miss either opportunity.
     * 
     * @param advancedTime Next advanced recruitment time
     * @param epicTime     Next epic recruitment time
     * @return Earliest time between the two
     */
    private LocalDateTime calculateNextExecution(LocalDateTime advancedTime, LocalDateTime epicTime) {
        return HeroRecruitmentNextRun.choose(advancedTime, epicTime, getFallbackTime());
    }

    /**
     * Caps a time at the next game reset.
     * 
     * <p>
     * Used for advanced recruitment since it resets daily and shouldn't
     * be scheduled beyond the game reset time.
     * 
     * @param time Time to cap
     * @return Original time if before reset, otherwise game reset time
     */
    private LocalDateTime capAtGameReset(LocalDateTime time) {
        LocalDateTime gameReset = GameTimeUtils.dailyResetTime();
        return getEarliest(time, gameReset);
    }

    /**
     * Returns the earliest of two LocalDateTime values, handling nulls safely.
     * 
     * <p>
     * Null handling:
     * <ul>
     * <li>If both null: returns fallback time (retry in 5 minutes)</li>
     * <li>If one null: returns the non-null value</li>
     * <li>If neither null: returns the earlier time</li>
     * </ul>
     * 
     * @param dt1 First datetime
     * @param dt2 Second datetime
     * @return Earliest datetime, or fallback if both null
     */
    private LocalDateTime getEarliest(LocalDateTime dt1, LocalDateTime dt2) {
        return HeroRecruitmentNextRun.choose(dt1, dt2, getFallbackTime());
    }

    /**
     * Gets the fallback time for when both chests miss a timer read.
     *
     * @return Current time plus {@value #OCR_FAILURE_RETRY_MINUTES} minutes
     */
    private LocalDateTime getFallbackTime() {
        return LocalDateTime.now().plusMinutes(OCR_FAILURE_RETRY_MINUTES);
    }

    // ===============================
    // TASK FRAMEWORK OVERRIDES
    // ===============================

    /**
     * Indicates that this task provides progress toward daily missions.
     * 
     * <p>
     * Hero recruitment typically counts toward "Recruit heroes" daily missions.
     * 
     * @return true to trigger daily mission progress checks
     */
    @Override
    public boolean provideDailyMissionProgress() {
        return true;
    }

    /**
     * Specifies the required starting screen location for this task.
     * 
     * <p>
     * This task can start from any screen as it performs its own navigation.
     * 
     * @return ANY as the required start location
     */
    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    // ===============================
    // INNER CLASSES
    // ===============================

    /**
     * Record containing recruitment processing result.
     * 
     * @param nextTime Next availability time (or fallback if extraction failed)
     * @param success  Whether OCR extraction was successful
     */
    private record RecruitmentResult(LocalDateTime nextTime, boolean success) {
    }
}
