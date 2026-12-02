package dev.frostguard.tasks.heroes;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.helper.TemplateSearchHelper;

import java.time.LocalDateTime;

/**
 * Task that claims daily troops from Expert Romulus.
 * 
 * <p>
 * <b>Game Mechanics:</b>
 * <ul>
 * <li>Romulus provides free troops daily from one troop building</li>
 * <li>User configures which troop type to claim (Infantry/Lancer/Marksman)</li>
 * <li>Claim button appears above the selected troop building</li>
 * <li>Three troop buildings exist on map, each with potential claim button</li>
 * <li>Search area restricted to prevent claiming from wrong building</li>
 * <li>The City row's right-side check moves the camera to that barracks</li>
 * <li>Back leaves the menu and is not part of this claim</li>
 * <li>Resets daily at 00:00 UTC</li>
 * </ul>
 * 
 * <p>
 * <b>Configuration:</b>
 * User must set {@link ConfigurationKeyEnum#EXPERT_ROMULUS_TROOPS_TYPE_STRING}
 * to one of: "Infantry", "Lancer", or "Marksman"
 * 
 * <p>
 * <b>Navigation Path:</b>
 * <ol>
 * <li>Home screen</li>
 * <li>City sidebar</li>
 * <li>Tap the check on the selected troop row so the camera moves to that barracks</li>
 * <li>Wait until the sidebar has closed</li>
 * <li>Romulus claim button becomes visible above the barracks</li>
 * <li>Tap claim button (within restricted search area)</li>
 * </ol>
 * 
 * <p>
 * <b>Scheduling:</b>
 * <ul>
 * <li>Success: Reschedules to next game reset</li>
 * <li>Not found: Assumes already claimed, reschedules to next game reset</li>
 * <li>Navigation failure: Retries in 10 minutes</li>
 * <li>Invalid config: Retries in 1 hour (gives user time to fix)</li>
 * </ul>
 * 
 * @author WoS Bot
 */
public class ExpertsRomulusTroopsRoutine extends DelayedTask {

    // ========================================================================
    // SEARCH CONFIGURATION CONSTANTS
    // ========================================================================

    /**
     * Maximum search attempts for Romulus claim button.
     * Multiple attempts needed due to:
     * - Button animations causing match percentage fluctuations
     * - Overlay clearing delays
     * - Camera movement completion time
     */
    private static final int MAX_CLAIM_BUTTON_ATTEMPTS = 10;

    /**
     * Match threshold for Romulus claim button detection.
     * Lower than standard 90% due to button animations,
     * consistent with other Romulus tasks.
     */
    private static final int CLAIM_BUTTON_THRESHOLD = 80;

    /**
     * Delay between search retry attempts in milliseconds.
     */
    private static final long SEARCH_RETRY_DELAY_MS = 300L;

    // ========================================================================
    // SEARCH AREA CONSTANTS
    // ========================================================================

    /**
     * Search area for Romulus claim button above troop buildings.
     * 
     * <p>
     * <b>Why restrict search area?</b>
     * Three troop buildings exist on the map (Infantry, Lancer, Marksman),
     * and each can have a Romulus claim button above it. Without restricting
     * the search area, the template matching might find and click the wrong
     * building's claim button. This area ensures we only search the region
     * where the user's selected troop building is located.
     */
    private static final AreaData CLAIM_BUTTON_SEARCH_AREA = new AreaData(
            new PointData(180, 351),
            new PointData(443, 600));

    // ========================================================================
    // RETRY TIMING CONSTANTS
    // ========================================================================

    private static final int NAVIGATION_RETRY_MINUTES = 10;
    private static final int INVALID_CONFIG_RETRY_HOURS = 1;
    private static final long CAMERA_MOVE_SETTLE_MS = 1_500L;

    // ========================================================================
    // SEARCH CONFIGURATION
    // ========================================================================

    /**
     * Predefined search configuration for Romulus troops claim button.
     * Uses restricted search area to prevent clicking wrong troop building.
     */
    private static final TemplateSearchHelper.SearchConfig ROMULUS_TROOPS_CLAIM_CONFIG = TemplateSearchHelper.SearchConfig
            .builder()
            .withMaxAttempts(MAX_CLAIM_BUTTON_ATTEMPTS)
            .withThreshold(CLAIM_BUTTON_THRESHOLD)
            .withDelay(SEARCH_RETRY_DELAY_MS)
            .withCoordinates(
                    CLAIM_BUTTON_SEARCH_AREA.topLeft(),
                    CLAIM_BUTTON_SEARCH_AREA.bottomRight())
            .build();

    // ========================================================================
    // CONSTRUCTOR
    // ========================================================================

    /**
     * Constructs a new ExpertsRomulusTroopsRoutine.
     * 
     * @param profile The profile this task will execute for
     * @param tpTask  The task type enum
     */
    public ExpertsRomulusTroopsRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    // ========================================================================
    // TASK CONFIGURATION
    // ========================================================================

    /**
     * This task requires starting from the HOME screen to access left menu.
     * 
     * @return HOME - ensures reliable navigation to troop building shortcuts
     */
    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    // ========================================================================
    // MAIN EXECUTION
    // ========================================================================

    /**
     * Executes the Romulus troops claiming process.
     * 
     * <p>
     * <b>Process:</b>
     * <ol>
     * <li>Load and validate troop type configuration</li>
     * <li>Open the selected barracks from its City row</li>
     * <li>Search for and claim Romulus troops</li>
     * <li>Reschedule appropriately based on outcome</li>
     * </ol>
     * 
     * <p>
     * <b>Early Exit:</b> Task exits immediately if:
     * <ul>
     * <li>Troop type configuration is invalid</li>
     * <li>Navigation to troop building fails</li>
     * </ul>
     */
    @Override
    protected void execute() {

        // Load and validate troop type configuration
        String troopType = loadTroopTypeConfiguration();
        if (troopType == null) {
            return; // Invalid config, already rescheduled
        }

        SidebarDestination barracks = barracksFor(troopType);
        if (barracks == null) {
            return; // Invalid troop type, already rescheduled
        }

        if (!navigateToTroopBuilding(barracks, troopType)) {
            return; // Navigation failed, already rescheduled
        }

        boolean claimed = attemptToClaimRomulusTroops(troopType);

        if (!claimed) {
            logInfo("Romulus claim button not found after " + MAX_CLAIM_BUTTON_ATTEMPTS +
                    " attempts. Assuming already claimed today");
        }

        rescheduleToGameReset();
    }

    // ========================================================================
    // CONFIGURATION LOADING
    // ========================================================================

    /**
     * Loads the troop type configuration from user profile.
     * 
     * @return The configured troop type string, or null if config missing
     */
    private String loadTroopTypeConfiguration() {
        String troopType = profile.getConfig(
                ConfigurationKeyEnum.EXPERT_ROMULUS_TROOPS_TYPE_STRING,
                String.class);

        if (troopType == null || troopType.trim().isEmpty()) {
            logError("Troop type configuration is missing. Please set " +
                    ConfigurationKeyEnum.EXPERT_ROMULUS_TROOPS_TYPE_STRING.name());
            rescheduleForInvalidConfig();
            return null;
        }

        logDebug("Configured troop type: " + troopType);
        return troopType;
    }

    /**
     * Converts the configured troop type to its City sidebar barracks row.
     *
     * <p>
     * Valid troop types: Infantry, Lancer, Marksman
     *
     * @param troopType The troop type string from configuration
     * @return The barracks row, or null if invalid
     */
    private SidebarDestination barracksFor(String troopType) {
        switch (troopType) {
            case "Infantry":
                return SidebarDestination.INFANTRY_CAMP;
            case "Lancer":
                return SidebarDestination.LANCER_CAMP;
            case "Marksman":
                return SidebarDestination.MARKSMAN_CAMP;
            default:
                logError("Invalid troop type in configuration: '" + troopType + "'. " +
                        "Valid options: Infantry, Lancer, Marksman. " +
                        "Please check your profile configs.");
                rescheduleForInvalidConfig();
                return null;
        }
    }

    // ========================================================================
    // NAVIGATION METHODS
    // ========================================================================

    /**
     * Opens the selected barracks from its City row.
     *
     * <p>
     * The left icon does not move the camera. The check on the right of the
     * Infantry, Lancer, or Marksman row does. Back leaves the menu, so this
     * path never presses it. The sidebar must close before the claim search.
     *
     * @param barracks  The configured troop row
     * @param troopType The troop type name (for logging)
     * @return true when the barracks view is open
     */
    private boolean navigateToTroopBuilding(SidebarDestination barracks, String troopType) {
        logInfo("Opening the " + troopType + " barracks from its City row");
        if (!navigationHelper.navigateToSidebarDestination(barracks)) {
            holdForNavigationRetry(troopType + " barracks row did not move the camera.");
            return false;
        }

        logInfo(troopType + " row opened the barracks");
        sleepTask(CAMERA_MOVE_SETTLE_MS);
        return true;
    }

    // ========================================================================
    // CLAIMING LOGIC
    // ========================================================================

    /**
     * Attempts to find and claim troops from Romulus claim button.
     * 
     * <p>
     * Uses predefined search configuration that:
     * <ul>
     * <li>Restricts search to specific screen area (avoids wrong building)</li>
     * <li>Handles multiple retry attempts (10 total)</li>
     * <li>Uses lower match threshold (80%) for animation tolerance</li>
     * <li>Includes delays between attempts for UI stabilization</li>
     * </ul>
     * 
     * <p>
     * <b>Why restrict search area?</b>
     * The game has three troop buildings on screen, and each can have a
     * Romulus claim button above it. Without restricting the search area,
     * template matching might find and click the claim button for a different
     * troop building than the user configured.
     * 
     * @param troopType The troop type name (for logging)
     * @return true if claim button was found and tapped, false otherwise
     */
    private boolean attemptToClaimRomulusTroops(String troopType) {
        logDebug("Searching for Romulus claim button for " + troopType);

        ImageSearchResultData claimButton = templateSearchHelper.locatePattern(
                TemplatesEnum.ROMULUS_CLAIM_TROOPS_BUTTON,
                ROMULUS_TROOPS_CLAIM_CONFIG);

        if (!claimButton.isFound()) {
            return false;
        }

        logInfo("Romulus claim button found - claiming " + troopType + " troops");
        tapInside(claimButton);
        sleepTask(1000); // Wait for claim animation to complete

        return true;
    }

    // ========================================================================
    // RESCHEDULING METHODS
    // ========================================================================

    /**
     * Reschedules the task to the next game reset (00:00 UTC).
     * 
     * <p>
     * Used for both success and failure cases:
     * <ul>
     * <li>Success: Troops claimed, wait for next daily reset</li>
     * <li>Failure: Assumes already claimed, wait for next daily reset</li>
     * </ul>
     */
    private void rescheduleToGameReset() {
        LocalDateTime nextReset = GameTimeUtils.dailyResetTime();
        reschedule(nextReset);
        logInfo("Rescheduled to next game reset: " +
                nextReset.format(DATETIME_FORMATTER));
    }

    /**
     * Reschedules the task for navigation retry (10 minutes).
     * 
     * <p>
     * Used when troop building shortcut is not found in left menu.
     * This typically indicates a temporary UI issue.
     */
    private void holdForNavigationRetry(String reason) {
        LocalDateTime retryTime = LocalDateTime.now().plusMinutes(NAVIGATION_RETRY_MINUTES);
        reschedule(retryTime);
        marchHelper.closeLeftMenu();
        logWarning(reason + " Retrying at " + retryTime.format(TIME_FORMATTER));
    }

    /**
     * Reschedules the task for invalid configuration retry (1 hour).
     * 
     * <p>
     * Used when troop type configuration is missing or invalid.
     * The longer delay gives the user time to notice the error and
     * update their profile configuration.
     */
    private void rescheduleForInvalidConfig() {
        LocalDateTime retryTime = LocalDateTime.now().plusHours(INVALID_CONFIG_RETRY_HOURS);
        reschedule(retryTime);
        logWarning("Invalid configuration. Retrying at " + retryTime.format(TIME_FORMATTER));
    }
}
