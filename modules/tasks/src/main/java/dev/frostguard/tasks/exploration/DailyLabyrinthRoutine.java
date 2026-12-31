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
import dev.frostguard.engine.helper.SettledFrameScope;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.tasks.lifecycle.FormationConfirmationDialog;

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
    /** Land of Heroes hero portraits and empty + slot sit under the capacity line. */
    private static final AreaData HERO_SLOT_AREA = new AreaData(
            new PointData(60, 160),
            new PointData(660, 420));

    // Timing constants
    private static final int MENU_NAVIGATION_DELAY = 1000;
    private static final int DUNGEON_OPEN_DELAY = 1500;
    private static final int STAGE_POLL_MS = 1000;
    private static final int STAGE_OPEN_BUDGET_MS = 8000;
    private static final int NAMEPLATE_RETAP_AFTER_MS = 2000;
    private static final int BATTLE_COMPLETION_DELAY = 3000;
    private static final int DEPLOY_PAGE_POLLS = 6;
    private static final int DEPLOY_PAGE_POLL_MS = 500;

    // The Deploy label is also the tail of Quick Deploy, so each is searched on its own side.
    static final AreaData DEPLOY_BUTTON_AREA = new AreaData(
            new PointData(360, 1130), new PointData(720, 1280));
    static final AreaData QUICK_DEPLOY_BUTTON_AREA = new AreaData(
            new PointData(0, 1130), new PointData(360, 1280));
    private static final AreaData QUICK_DEPLOY_PROMPT_AREA = new AreaData(
            new PointData(300, 620), new PointData(680, 900));

    boolean challengeAttempted;
    private String failureSnapshot = "";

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
        failureSnapshot = "";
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
            TaskControlSignals.rethrowControlSignal(e);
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
            tapNameplate(next);
            sleepTask(DUNGEON_OPEN_DELAY);
            challengeAttempted = false;
            if (waitForOpenedStage(next)) {
                completed++;
            } else {
                if (!challengeAttempted) {
                    rememberFailure(TaskDiagnosticSnapshots.capture(
                            emuManager, EMULATOR_NUMBER, "labyrinth", "stage-controls-missing", profile));
                    if (nameplateStillShown(next) != null) {
                        logInfo("That labyrinth area did not open; " + failureSnapshot + ".");
                        continue;
                    }
                    logInfo("That labyrinth area has no challenge ready; " + failureSnapshot + ".");
                } else {
                    logInfo("That labyrinth area's challenge did not finish.");
                }
                dismissFormationConfirmationIfPresent();
                pressBack();
                sleepTask(MENU_NAVIGATION_DELAY);
            }
        }
        // Leave any leftover formation Confirmation before TaskQueue looks for home.
        dismissFormationConfirmationIfPresent();
        logInfo("Completed " + completed + " open labyrinth area" + (completed == 1 ? "" : "s") + ".");
        return completed > 0;
    }

    private PointData nextOpenDungeon(List<PointData> visited) {
        List<PointData> open = openDungeons();
        if (!open.isEmpty() || visited.isEmpty()) {
            return unvisited(open, visited);
        }
        for (int look = 0; look < 2; look++) {
            pressBack();
            sleepTask(700);
            open = openDungeons();
            if (!open.isEmpty()) {
                return unvisited(open, visited);
            }
        }
        return null;
    }

    List<PointData> openDungeons() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        return LabyrinthOverview.openDungeons(ImageConverter.toBufferedImage(frame));
    }

    static PointData unvisited(List<PointData> open, List<PointData> visited) {
        for (PointData dungeon : open) {
            if (visited.stream().noneMatch(previous -> sameDungeon(previous, dungeon))) {
                return dungeon;
            }
        }
        return null;
    }

    private static boolean sameDungeon(PointData first, PointData second) {
        int dx = first.getX() - second.getX();
        int dy = first.getY() - second.getY();
        return dx * dx + dy * dy < 80 * 80;
    }

    /** The nameplate when the overview still shows it, otherwise null. */
    private PointData nameplateStillShown(PointData dungeon) {
        for (PointData open : openDungeons()) {
            if (sameDungeon(open, dungeon)) {
                return open;
            }
        }
        return null;
    }

    /**
     * The nameplate tap starts a transition that is still the overview for
     * several seconds. One search after the short open delay reports the stage
     * as missing while it is still arriving.
     */
    boolean waitForOpenedStage(PointData dungeon) {
        int waited = 0;
        boolean announced = false;
        boolean retapChecked = false;
        while (true) {
            if (stageControlsVisible()) {
                return true;
            }
            // A challenge that started and failed is not retried within the same visit.
            if (challengeAttempted || waited >= STAGE_OPEN_BUDGET_MS) {
                return false;
            }
            if (!retapChecked && waited >= NAMEPLATE_RETAP_AFTER_MS) {
                retapChecked = true;
                // The first tap is sometimes ignored and the overview stays up.
                PointData nameplate = nameplateStillShown(dungeon);
                if (nameplate != null) {
                    logInfo("The Labyrinth overview is still shown. Tapping the area again at ("
                            + nameplate.getX() + ", " + nameplate.getY() + ").");
                    tapNameplate(nameplate);
                }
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

    void tapNameplate(PointData point) {
        tapAround(point);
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
        // One frame for every stage control: the Normal Challenge label also matches inside Quick Challenge.
        ImageSearchResultData quickChallengeResult = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_CHALLENGE_CURRENT,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (!quickChallengeResult.isFound()) {
            quickChallengeResult = templateSearchHelper.locatePattern(
                    TemplatesEnum.LABYRINTH_QUICK_CHALLENGE,
                    SearchConfigConstants.DEFAULT_SINGLE);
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

        challengeAttempted = true;
        tapInside(normalChallengeResult);
        sleepTask(800);

        ImageSearchResultData deployResult = waitForDeployPage();
        if (deployResult == null) {
            warnWithSnapshot("deploy-missing", "Could not find 'Deploy' button for the open labyrinth area");
            return false;
        }

        prepareFormation();
        deployResult = locateDeploy();
        if (!deployResult.isFound()) {
            warnWithSnapshot("deploy-missing", "Labyrinth Deploy button disappeared after preparing the formation");
            return false;
        }

        // Land of Heroes with an empty hero + slot rejects Deploy; Dec 7 Lana/Mallory
        // frames stayed on this page after a false completion.
        if (hasEmptyHeroSlot()) {
            warnWithSnapshot("deploy-incomplete-heroes",
                    "Labyrinth Deploy page is missing a hero slot; area is not counted as completed");
            return false;
        }

        logInfo("'Deploy' button found. Deploying troops for the open labyrinth area.");
        tapInside(deployResult);
        sleepTask(BATTLE_COMPLETION_DELAY);

        // A missed Deploy tap leaves Land of Heroes open; Android Back does not leave it.
        // Deploy-absent alone is not success: the formation editor also hides Deploy.
        if (!confirmDeployLeft()) {
            if (hasEmptyHeroSlot()) {
                warnWithSnapshot("deploy-incomplete-heroes",
                        "Labyrinth Deploy stayed open with an empty hero slot; area is not counted as completed");
                return false;
            }
            ImageSearchResultData retry = locateDeploy();
            if (retry.isFound()) {
                logInfo("Deploy page still open after the first tap. Retrying Deploy once.");
                tapInside(retry);
                sleepTask(BATTLE_COMPLETION_DELAY);
            }
        }
        if (dismissFormationConfirmationIfPresent()) {
            logWarning("Labyrinth formation Confirmation after Deploy leave; Exit tapped; "
                    + "area is not counted as completed.");
            return false;
        }
        if (!confirmDeployLeft()) {
            warnWithSnapshot("deploy-unchanged",
                    "Labyrinth Deploy page remained open after retry; area is not counted as completed");
            return false;
        }
        if (!answerDeployConfirmation()) {
            return false;
        }
        if (!finishDeployLeave()) {
            dismissFormationConfirmationIfPresent();
            return false;
        }
        return true;
    }

    /** Waits for Squad Config or the single formation page, answering a weekly Quick Deploy prompt on the way. */
    private ImageSearchResultData waitForDeployPage() {
        for (int poll = 0; poll < DEPLOY_PAGE_POLLS; poll++) {
            if (confirmWeeklyQuickDeploy()) {
                sleepTask(MENU_NAVIGATION_DELAY);
            }
            SettledFrameScope.invalidateCurrent();
            ImageSearchResultData deploy = locateDeploy();
            if (deploy.isFound()) {
                return deploy;
            }
            sleepTask(DEPLOY_PAGE_POLL_MS);
        }
        return null;
    }

    private ImageSearchResultData locateDeploy() {
        return templateSearchHelper.locatePattern(TemplatesEnum.LABYRINTH_DEPLOY, within(DEPLOY_BUTTON_AREA));
    }

    private static SearchConfig within(AreaData area) {
        return SearchConfig.builder()
                .withArea(area)
                .withThreshold(90)
                .withMaxAttempts(1)
                .withDelay(0)
                .build();
    }

    /**
     * Multi-squad Land of Heroes and Gaia Heart show Quick Deploy on Squad Config.
     * The single formation page has Equalize instead, and a squad below capacity
     * raises a Confirmation after Deploy.
     */
    private void prepareFormation() {
        ImageSearchResultData quickDeploy = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_DEPLOY, within(QUICK_DEPLOY_BUTTON_AREA));
        if (quickDeploy.isFound()) {
            logInfo("'Quick Deploy' button found. Filling the Labyrinth squads.");
            tapInside(quickDeploy);
            sleepTask(800);
            confirmWeeklyQuickDeploy();
            sleepTask(MENU_NAVIGATION_DELAY);
            return;
        }
        ImageSearchResultData equalize = templateSearchHelper.locatePattern(
                TemplatesEnum.RALLY_EQUALIZE_BUTTON, within(CommonGameAreas.RALLY_BOTTOM_BUTTON_BAR));
        if (equalize.isFound()) {
            logInfo("Equalizing the Labyrinth formation before Deploy.");
            tapInside(equalize);
            sleepTask(MENU_NAVIGATION_DELAY);
            return;
        }
        logInfo("Neither Quick Deploy nor Equalize is shown; deploying the current Labyrinth formation.");
    }

    /** Returns false when an unrecognized Confirmation blocks the deployment. */
    private boolean answerDeployConfirmation() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        LabyrinthDeployConfirmation.Evidence evidence = LabyrinthDeployConfirmation.inspect(frame);
        if (!evidence.present()) {
            return true;
        }
        String seen = evidence.describe();
        if (!evidence.accepted()) {
            String snapshot = TaskDiagnosticSnapshots.capture(frame, "labyrinth", "deploy-confirmation-unknown", profile);
            rememberFailure(snapshot);
            logWarning("Labyrinth Deploy opened an unrecognized Confirmation (" + seen
                    + "); area is not counted as completed; " + snapshot + ".");
            pressBack();
            sleepTask(MENU_NAVIGATION_DELAY);
            return false;
        }
        logInfo("Confirming the Labyrinth deployment prompt (" + seen + ").");
        tapInside(evidence.confirm());
        sleepTask(BATTLE_COMPLETION_DELAY);
        if (LabyrinthDeployConfirmation.inspect(emuManager.captureScreen(EMULATOR_NUMBER)).present()) {
            warnWithSnapshot("deploy-confirmation-unchanged",
                    "Labyrinth deployment Confirmation stayed open after its confirm tap; "
                            + "area is not counted as completed");
            pressBack();
            sleepTask(MENU_NAVIGATION_DELAY);
            return false;
        }
        if (!confirmDeployLeft()) {
            warnWithSnapshot("deploy-unchanged",
                    "Labyrinth Deploy page returned after its Confirmation; area is not counted as completed");
            return false;
        }
        return true;
    }

    private boolean confirmDeployLeft() {
        ImageSearchResultData stillOpen = locateDeploy();
        return stillOpen == null || !stillOpen.isFound();
    }

    /**
     * After Deploy disappears: stage chrome is success; formation Confirmation is
     * failure after Exit; otherwise try result-skip (battle) without a blind Back
     * that opens Confirmation from the formation editor.
     */
    private boolean finishDeployLeave() {
        if (dismissFormationConfirmationIfPresent()) {
            logWarning("Labyrinth formation Confirmation after Deploy; Exit tapped; area is not counted as completed.");
            return false;
        }
        if (stageChallengeControlsVisible()) {
            return true;
        }

        // Kept so a return to Deploy shows what covered it before the skip taps.
        RawImageData beforeSkip = emuManager.captureScreen(EMULATOR_NUMBER);
        tapInside(RESULT_SKIP_BUTTON, RESULT_SKIP_BUTTON, 10, 50);
        sleepTask(700);
        if (dismissFormationConfirmationIfPresent()) {
            return stageChallengeControlsVisible();
        }
        if (stageChallengeControlsVisible()) {
            return true;
        }
        if (!confirmDeployLeft()) {
            String snapshot = TaskDiagnosticSnapshots.capture(beforeSkip, "labyrinth", "deploy-reopened", profile);
            rememberFailure(snapshot);
            logWarning("Labyrinth Deploy page reopened after the battle skip; area is not counted as completed; "
                    + snapshot + ".");
            pressBack();
            sleepTask(700);
            dismissFormationConfirmationIfPresent();
            return false;
        }
        // Battle result path: Deploy gone, no Confirmation, no stage yet — one careful Back.
        pressBack();
        sleepTask(700);
        dismissFormationConfirmationIfPresent();
        if (stageChallengeControlsVisible() || confirmDeployLeft()) {
            return true;
        }
        warnWithSnapshot("deploy-formation-stuck",
                "Labyrinth left Deploy without battle/stage evidence; area is not counted as completed");
        return false;
    }

    private void warnWithSnapshot(String type, String message) {
        String snapshot = TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "labyrinth", type, profile);
        rememberFailure(snapshot);
        logWarning(message + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
    }

    private void rememberFailure(String snapshot) {
        if (failureSnapshot.isBlank()) {
            failureSnapshot = snapshot;
        }
    }

    private boolean stageChallengeControlsVisible() {
        ImageSearchResultData current = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_CHALLENGE_CURRENT,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (current != null && current.isFound()) {
            return true;
        }
        ImageSearchResultData quick = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_QUICK_CHALLENGE,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (quick != null && quick.isFound()) {
            return true;
        }
        ImageSearchResultData raid = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_RAID_CHALLENGE,
                SearchConfigConstants.DEFAULT_SINGLE);
        if (raid != null && raid.isFound()) {
            return true;
        }
        ImageSearchResultData challenge = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_NORMAL_CHALLENGE,
                SearchConfigConstants.DEFAULT_SINGLE);
        return challenge != null && challenge.isFound();
    }

    /** Exit discards unsaved formation edits; never Save and Exit. */
    boolean dismissFormationConfirmationIfPresent() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        FormationConfirmationDialog.Evidence evidence = FormationConfirmationDialog.inspect(frame);
        if (!evidence.detected()) {
            return false;
        }
        logInfo("Formation Confirmation verified; tapping Exit to discard unsaved lineup edits"
                + "; titlePattern="
                + String.format(java.util.Locale.ROOT, "%.1f", evidence.title().getMatchScore())
                + "%; exitPattern="
                + String.format(java.util.Locale.ROOT, "%.1f", evidence.exit().getMatchScore())
                + "%");
        if (!tapInside(evidence.exit())) {
            logWarning("Formation Confirmation Exit area unavailable; no Save and Exit fallback.");
            return false;
        }
        sleepTask(MENU_NAVIGATION_DELAY);
        return true;
    }

    private boolean hasEmptyHeroSlot() {
        ImageSearchResultData emptySlot = templateSearchHelper.locatePattern(
                TemplatesEnum.LABYRINTH_EMPTY_HERO_SLOT,
                SearchConfig.builder()
                        .withArea(HERO_SLOT_AREA)
                        .withThreshold(85)
                        .withMaxAttempts(1)
                        .withDelay(0)
                        .build());
        return emptySlot != null && emptySlot.isFound();
    }

    /**
     * The update shows a weekly Quick Deploy explanation. Check its empty box,
     * then confirm the blue Quick Deploy button before looking for Deploy.
     */
    private boolean confirmWeeklyQuickDeploy() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        ImageSearchResultData prompt = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                TemplatesEnum.LABYRINTH_QUICK_DEPLOY,
                QUICK_DEPLOY_PROMPT_AREA.topLeft(),
                QUICK_DEPLOY_PROMPT_AREA.bottomRight(),
                90);
        if (!prompt.isFound()) {
            return false;
        }

        PointData checkbox = LabyrinthQuickDeployPrompt.locateCheckbox(
                ImageConverter.toBufferedImage(frame));
        if (checkbox == null) {
            logInfo("Weekly Quick Deploy prompt is open without an empty checkbox; confirming it as is.");
        } else {
            logInfo("Checking the weekly Quick Deploy box at " + checkbox);
            tapNear(checkbox);
            sleepTask(300);
        }
        logInfo("Confirming Quick Deploy at " + prompt.getPoint());
        tapInside(prompt);
        sleepTask(400);
        return true;
    }

    /**
     * Reschedules the task for one hour later with a reason
     * 
     * @param reason the reason for rescheduling
     */
    private void rescheduleOneHourLater(String reason) {
        LocalDateTime nextExecution = LocalDateTime.now().plusHours(1);
        logWarning(reason + ". Rescheduling task for one hour later."
                + (failureSnapshot.isBlank() ? "" : " " + failureSnapshot));
        this.reschedule(nextExecution);
    }

}
