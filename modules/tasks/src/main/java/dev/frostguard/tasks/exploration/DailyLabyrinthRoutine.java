package dev.frostguard.tasks.exploration;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.nav.SearchConfigConstants;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Completes the daily labyrinth challenge. The Daily sidebar opens the overview,
 * so the active purple nameplate is opened before Raid, Claim, and Challenge.
 */
public class DailyLabyrinthRoutine extends DelayedTask {

    // =========================== CONSTANTS ===========================

    // Navigation points
    private static final PointData SKIP_BUTTON = new PointData(71, 827);
    private static final PointData RESULT_SKIP_BUTTON = new PointData(640, 175);

    // Timing constants
    private static final int MENU_NAVIGATION_DELAY = 1000;
    private static final int DUNGEON_OPEN_DELAY = 1500;
    private static final int STAGE_POLL_MS = 1000;
    private static final int STAGE_OPEN_BUDGET_MS = 8000;
    private static final int BATTLE_COMPLETION_DELAY = 3000;

    // =========================== CONSTRUCTOR ===========================

    public DailyLabyrinthRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    // =========================== TASK OVERRIDES ===========================

    @Override
    public boolean provideDailyMissionProgress() {
        return true;
    }

    @Override
    public LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {

        try {
            // Step 1: Navigate to labyrinth menu
            if (!navigateToLabyrinthMenu()) {
                rescheduleOneHourLater("Failed to navigate to the Labyrinth menu");
                return;
            }

            if (!challengeOpenAreas()) {
                rescheduleOneHourLater("No open labyrinth area had a challenge ready");
                return;
            }

            reschedule(GameTimeUtils.dailyResetTime());

        } catch (Exception e) {
            logError("An error occurred during the Labyrinth task: " + e.getMessage());
            rescheduleOneHourLater("Unexpected error during execution: " + e.getMessage());
        }
    }

    // =========================== NAVIGATION METHODS ===========================

    /**
     * Opens the side menu, switches to city tab, scrolls down and searches for
     * labyrinth
     * 
     * @return true if navigation was successful, false otherwise
     */
    private boolean navigateToLabyrinthMenu() {
        logInfo("Navigating to the Labyrinth menu...");

        if (navigationHelper.navigateToLabyrinth()) {
            logInfo("Successfully navigated to the Labyrinth menu.");
            return true;
        }
        logWarning("Labyrinth menu item not found.");
        return false;
    }

    // =========================== CHALLENGE EXECUTION ===========================

    /**
     * Land of Heroes is Monday and Tuesday. Cave of Monsters and Charm Mine are
     * Wednesday and Thursday. Research Center and Gear Forge are Friday and
     * Saturday. Gaia Heart is Sunday. The open ones carry purple nameplates.
     */
    private boolean challengeOpenAreas() {
        List<PointData> visited = new ArrayList<>();
        int completed = 0;
        for (int pass = 0; pass < 6; pass++) {
            PointData next = nextOpenDungeon(visited);
            if (next == null) {
                break;
            }
            visited.add(next);
            logInfo("Opening an open labyrinth area at (" + next.getX() + ", " + next.getY() + ").");
            tapAround(next);
            sleepTask(DUNGEON_OPEN_DELAY);
            if (waitForOpenedStage()) {
                completed++;
            } else {
                logInfo("That labyrinth area has no challenge ready.");
                pressBack();
                sleepTask(MENU_NAVIGATION_DELAY);
            }
        }
        logInfo("Completed " + completed + " open labyrinth area" + (completed == 1 ? "" : "s") + ".");
        return completed > 0;
    }

    private PointData nextOpenDungeon(List<PointData> visited) {
        PointData found = findUnvisitedDungeon(visited);
        if (found != null || visited.isEmpty()) {
            return found;
        }
        for (int look = 0; look < 2; look++) {
            pressBack();
            sleepTask(700);
            found = findUnvisitedDungeon(visited);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private PointData findUnvisitedDungeon(List<PointData> visited) {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        BufferedImage image = ImageConverter.toBufferedImage(frame);
        for (PointData dungeon : LabyrinthOverview.openDungeons(image)) {
            boolean seen = false;
            for (PointData previous : visited) {
                int dx = previous.getX() - dungeon.getX();
                int dy = previous.getY() - dungeon.getY();
                if (dx * dx + dy * dy < 80 * 80) {
                    seen = true;
                    break;
                }
            }
            if (!seen) {
                return dungeon;
            }
        }
        return null;
    }

    /**
     * The nameplate tap starts a transition that is still the overview for
     * several seconds. One search after the short open delay reports the stage
     * as missing while it is still arriving.
     */
    boolean waitForOpenedStage() {
        int waited = 0;
        boolean announced = false;
        while (true) {
            if (stageControlsVisible()) {
                return true;
            }
            if (waited >= STAGE_OPEN_BUDGET_MS) {
                return false;
            }
            if (!announced) {
                logInfo("The labyrinth stage is not ready yet. Waiting for the challenge controls.");
                announced = true;
            }
            int step = Math.min(STAGE_POLL_MS, STAGE_OPEN_BUDGET_MS - waited);
            sleepTask(step);
            waited += step;
        }
    }

    boolean stageControlsVisible() {
        return completeVisibleChallenge();
    }

    private boolean completeVisibleChallenge() {
        if (attemptQuickChallenge()) {
            return true;
        }
        if (attemptRaidChallenge()) {
            claimRaidRewardsIfPresent();
            if (attemptQuickChallenge()) {
                return true;
            }
            return attemptNormalChallenge();
        }
        return attemptNormalChallenge();
    }

    private void claimRaidRewardsIfPresent() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        BufferedImage image = ImageConverter.toBufferedImage(frame);
        PointData claim = LabyrinthOverview.raidRewardClaim(image);
        if (claim == null) {
            logInfo("Raid rewards claim was not shown.");
            return;
        }
        logInfo("Claiming labyrinth raid rewards at (" + claim.getX() + ", " + claim.getY() + ").");
        tapAround(claim);
        sleepTask(MENU_NAVIGATION_DELAY);
    }

    private void tapAround(PointData point) {
        tapInside(new AreaData(
                new PointData(point.getX() - 12, point.getY() - 8),
                new PointData(point.getX() + 12, point.getY() + 8)));
    }

    /**
     * Attempts to execute a quick challenge
     */
    private boolean attemptQuickChallenge() {
        ImageSearchResultData quickChallengeResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_CHALLENGE_CURRENT,
                SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!quickChallengeResult.isFound()) {
            quickChallengeResult = templateSearchHelper.locatePattern(
                    TemplatesEnum.LABYRINTH_QUICK_CHALLENGE,
                    SearchConfigConstants.SINGLE_WITH_RETRIES);
        }
        if (quickChallengeResult.isFound()) {
            logInfo("'Quick Challenge' is available in the open labyrinth area.");
            tapInside(quickChallengeResult);
            sleepTask(MENU_NAVIGATION_DELAY);

            // Skip battle animation
            tapNear(SKIP_BUTTON);
            sleepTask(300);
            tapInside(SKIP_BUTTON, SKIP_BUTTON, 10, 50);
            pressBack();
            return true;
        }
        return false;
    }

    /**
     * Attempts to execute a raid challenge
     */
    private boolean attemptRaidChallenge() {
        ImageSearchResultData raidResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_RAID_CHALLENGE,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (raidResult.isFound()) {
            logInfo("'Raid' is available in the open labyrinth area.");
            tapInside(raidResult);
            sleepTask(MENU_NAVIGATION_DELAY);
            return true;
        }
        return false;
    }

    /**
     * Attempts to execute a normal challenge
     */
    private boolean attemptNormalChallenge() {
        ImageSearchResultData normalChallengeResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_NORMAL_CHALLENGE,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (!normalChallengeResult.isFound()) {
            logDebug("No 'Normal Challenge' button found in the open labyrinth area.");
            return false;
        }

        tapInside(normalChallengeResult);
        sleepTask(300);

        // Try quick deploy first. The weekly prompt covers the page Deploy button.
        ImageSearchResultData quickDeployResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_DEPLOY,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (quickDeployResult.isFound()) {
            logInfo("'Quick Deploy' button found. Deploying for the open labyrinth area.");
            tapInside(quickDeployResult);
            sleepTask(400);
            confirmWeeklyQuickDeploy();
        }

        // Deploy troops
        ImageSearchResultData deployResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_DEPLOY,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (deployResult.isFound()) {
            logInfo("'Deploy' button found. Deploying troops for the open labyrinth area.");
            tapInside(deployResult);
            sleepTask(BATTLE_COMPLETION_DELAY);

            // Skip battle results
            tapInside(RESULT_SKIP_BUTTON, RESULT_SKIP_BUTTON, 10, 50);
            pressBack();
            return true;
        }

        logWarning("Could not find 'Deploy' button for the open labyrinth area.");
        return false;
    }

    /**
     * The update shows a weekly Quick Deploy explanation. Check its empty box,
     * then confirm the blue Quick Deploy button before looking for Deploy.
     */
    private void confirmWeeklyQuickDeploy() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        ImageSearchResultData prompt = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                TemplatesEnum.LABYRINTH_QUICK_DEPLOY,
                new PointData(300, 620),
                new PointData(680, 900),
                90);
        if (!prompt.isFound()) {
            return;
        }

        PointData checkbox = LabyrinthQuickDeployPrompt.locateCheckbox(
                ImageConverter.toBufferedImage(frame));
        if (checkbox == null) {
            logWarning("Weekly Quick Deploy prompt is open, but its checkbox was not found.");
            return;
        }
        logInfo("Checking the weekly Quick Deploy box at " + checkbox);
        tapNear(checkbox);
        sleepTask(300);
        logInfo("Confirming Quick Deploy at " + prompt.getPoint());
        tapInside(prompt);
        sleepTask(400);
    }

    /**
     * Reschedules the task for one hour later with a reason
     * 
     * @param reason the reason for rescheduling
     */
    private void rescheduleOneHourLater(String reason) {
        LocalDateTime nextExecution = LocalDateTime.now().plusHours(1);
        logWarning(reason + ". Rescheduling task for one hour later.");
        this.reschedule(nextExecution);
    }

}
