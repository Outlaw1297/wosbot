package dev.frostguard.tasks.exploration;

import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.error.StopExecutionException;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.ImageConverter;

import java.time.LocalDateTime;
import java.time.Duration;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class TundraTrekAutoRoutine extends DelayedTask {

    // ===================== IMMUTABLE RESULT CLASS =====================
    private static class WaitOutcome {
        final boolean finished; // Reached 0/100
        final boolean anyParsed; // At least one OCR parse succeeded
        final boolean stagnated; // Value parsed but didn't decrease within timeout

        WaitOutcome(boolean finished, boolean anyParsed, boolean stagnated) {
            this.finished = finished;
            this.anyParsed = anyParsed;
            this.stagnated = stagnated;
        }
    }

    private enum TrekStart {
        IDLE,
        AUTO,
        LOCKED,
        NONE
    }

    // ===================== CONSTANTS =====================
    /**
     * Idle label on the open trek screen. Measured on a 720x1280 frame at
     * (584,1155)-(677,1200), which read "Idle".
     */
    private static final PointData IDLE_LABEL_TOP_LEFT = new PointData(584, 1155);
    private static final PointData IDLE_LABEL_BOTTOM_RIGHT = new PointData(677, 1200);
    private static final PointData IDLE_LABEL = new PointData(630, 1177);

    /**
     * Auto label directly under Idle. Measured at (583,1216)-(675,1259),
     * which read "Auto".
     */
    private static final PointData AUTO_LABEL_TOP_LEFT = new PointData(583, 1216);
    private static final PointData AUTO_LABEL_BOTTOM_RIGHT = new PointData(675, 1259);
    private static final PointData AUTO_LABEL = new PointData(629, 1237);

    /**
     * Blue confirm button shared by the Idle Trek and Auto Trek dialogs.
     * Idle measured (195,816)-(513,927); Auto measured (200,795)-(510,906).
     * Both read the selected trek count, such as "110".
     */
    private static final PointData CONFIRM_COUNT_TOP_LEFT = new PointData(190, 790);
    private static final PointData CONFIRM_COUNT_BOTTOM_RIGHT = new PointData(530, 940);
    /**
     * Digits on the blue Idle button. The wider confirm box also contains the
     * backpack icon, which read as "oe" and hid the 20 on 10 November 2026.
     * The digits themselves are (367, 864)-(405, 886).
     */
    private static final PointData CONFIRM_DIGITS_TOP_LEFT = new PointData(364, 858);
    private static final PointData CONFIRM_DIGITS_BOTTOM_RIGHT = new PointData(412, 894);
    /** Red "Idle Trek" banner. The dialog is open when this title is visible. */
    private static final PointData IDLE_DIALOG_TITLE_TOP_LEFT = new PointData(230, 345);
    private static final PointData IDLE_DIALOG_TITLE_BOTTOM_RIGHT = new PointData(500, 405);
    private static final PointData IDLE_CONFIRM = new PointData(354, 871);
    private static final PointData AUTO_CONFIRM = new PointData(355, 850);

    /**
     * Unchecked "Auto-manage options and mini-games" box on the Auto dialog.
     * Measured at (106,745)-(176,811).
     */
    private static final PointData AUTO_MANAGE_CHECKBOX = new PointData(141, 778);

    // OCR region for trek counter (e.g., "14/100")
    private static final PointData TREK_COUNTER_TOP_LEFT = new PointData(516, 22);
    private static final PointData TREK_COUNTER_BOTTOM_RIGHT = new PointData(610, 60);

    // OCR region offsets for fallback attempts
    private static final int[][] OCR_REGION_OFFSETS = {
            { 0, 0 }, // Primary position
            { -2, 1 }, { 2, -1 }, // Minor adjustments
            { 3, 0 }, { -2, -3 } // Edge case fallbacks
    };

    // Timeout durations
    private static final Duration STAGNATION_TIMEOUT = Duration.ofMinutes(1);
    private static final Duration NO_PARSE_TIMEOUT = Duration.ofMinutes(3);

    public TundraTrekAutoRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected void execute() {

        try {
            if (!navigateToTundraMenu()) {
                return;
            }

            if (checkIfAlreadyComplete()) {
                return;
            }

            TrekStart start = startTrekMode();
            if (start == TrekStart.IDLE) {
                return;
            }
            if (start == TrekStart.AUTO) {
                handleAutomationCompletion();
                return;
            }
            if (start == TrekStart.LOCKED) {
                LocalDateTime retryAt = TundraTrekSchedule.controlsUnavailablePark(LocalDateTime.now());
                logInfo("Trek automation is not available on this account yet. Next check at "
                        + retryAt.format(DATETIME_FORMATTER) + ".");
                pressBack();
                sleepTask(500);
                reschedule(retryAt);
                return;
            }

            LocalDateTime retryAt = TundraTrekSchedule.controlsUnavailablePark(LocalDateTime.now());
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "tundratrek", "idle-auto-unavailable", profile);
            logWarning("Idle and Auto were both unavailable on the trek screen. Next check at "
                    + retryAt.format(DATETIME_FORMATTER)
                    + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(retryAt);
        } catch (StopExecutionException ex) {
            throw ex;
        } catch (Exception e) {
            TaskControlSignals.rethrowControlSignal(e);
            logError("Unexpected error during TundraTrekAuto task: " + e.getMessage(), e);
            holdForRetry(Duration.ofHours(1), "Unexpected error");
        }
    }

    /**
     * Opens Trek from the Daily blue Go control. A missing row parks for six hours;
     * a found row that does not open still retries shortly with a nav snapshot.
     */
    private boolean navigateToTundraMenu() {
        logInfo("Opening Tundra Trek from the Daily row button");
        SidebarRowLookup row = navigationHelper.findSidebarDestinationRowWithStatus(
                SidebarDestination.TUNDRA_TREK);
        if (row.status() == SidebarRowLookup.Status.DESTINATION_ABSENT) {
            LocalDateTime retryAt = TundraTrekSchedule.absentRowPark(LocalDateTime.now());
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "tundratrek", "row-absent", profile);
            logInfo("Tundra Trek row is absent from the Daily sidebar. Next check at "
                    + retryAt.format(DATETIME_FORMATTER)
                    + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(retryAt);
            navigationHelper.closeSidebar();
            return false;
        }
        // The left row icon does not open the trek. The blue arrow on that row does.
        if (!navigationHelper.navigateToSidebarDestination(SidebarDestination.TUNDRA_TREK)) {
            LocalDateTime retryAt = TundraTrekSchedule.openFailedRetry(LocalDateTime.now());
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "tundratrek", "row-open-failed", profile);
            logWarning("Tundra Trek row button did not open the trek. Next check at "
                    + retryAt.format(DATETIME_FORMATTER)
                    + (snapshot.isBlank() ? "" : "; " + snapshot) + ".");
            reschedule(retryAt);
            return false;
        }
        logInfo("Daily Tundra Trek button opened the trek screen");
        return true;
    }

    /**
     * Check if trek counter is already at 0/100
     */
    private boolean checkIfAlreadyComplete() {
        Integer remaining = readTrekCounterOnce();

        if (remaining != null) {
            logInfo("Pre-check: Trek counter at " + remaining + "/100");

            if (remaining <= 0) {
                logInfo("Trek already complete (0/100). Exiting event.");
                pressBack();
                sleepTask(500);
                reschedule(GameTimeUtils.dailyResetTime());
                return true;
            }
        } else {
            logDebug("Pre-check: Could not read counter. Proceeding with automation.");
        }

        return false;
    }

    /**
     * Idle is the preferred mode. It leaves the trek screen and keeps running,
     * with the remaining count shown on the city. Auto is the fallback and
     * stays on the trek screen, so only that mode waits on the top counter.
     */
    private TrekStart startTrekMode() {
        dismissCompletedIdleSummary();
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        TundraTrekControls.Locks locks = frame == null ? new TundraTrekControls.Locks(false, false, false)
                : TundraTrekControls.locks((template, area) -> emuManager.locatePattern(EMULATOR_NUMBER, frame,
                        template, area.topLeft(), area.bottomRight(), TundraTrekControls.THRESHOLD));
        if (locks.blocksAll()) {
            logInfo("Idle and Auto both show a lock.");
            return TrekStart.LOCKED;
        }
        if (locks.idle() && locks.eventOpen()) {
            logInfo("Idle is locked and an open trek event covers Auto.");
            return TrekStart.LOCKED;
        }
        logInfo("Choosing Idle when it is available, otherwise Auto");
        if (locks.idle()) {
            logInfo("Idle is locked on this account. Trying Auto.");
        } else if (labelReads(IDLE_LABEL_TOP_LEFT, IDLE_LABEL_BOTTOM_RIGHT, "idle")) {
            if (startIdleTrek()) {
                return TrekStart.IDLE;
            }
            if (idleDialogVisible()) {
                logInfo("Idle dialog is still open. Leaving Auto alone and retrying in 10 minutes.");
                reschedule(LocalDateTime.now().plusMinutes(10));
                return TrekStart.IDLE;
            }
            logInfo("Idle did not start. Trying Auto.");
        } else {
            logInfo("Idle label was not on the trek screen. Trying Auto.");
        }
        if (locks.auto()) {
            logInfo("Auto is locked on this account.");
            return TrekStart.NONE;
        }
        if (labelReads(AUTO_LABEL_TOP_LEFT, AUTO_LABEL_BOTTOM_RIGHT, "auto")
                && startAutoTrek()) {
            return TrekStart.AUTO;
        }
        return TrekStart.NONE;
    }

    private void dismissCompletedIdleSummary() {
        String banner = readRegion(new PointData(150, 740), new PointData(570, 980)).toLowerCase();
        if (!banner.contains("completed") && !banner.contains("end idle") && !banner.contains("trek ended")) {
            return;
        }
        logInfo("Idle Trek already finished (" + banner + "). Ending it and dismissing rewards.");
        tapNear(new PointData(360, 900));
        sleepTask(1500);
        tapNear(new PointData(360, 1000));
        sleepTask(1000);
    }

    private boolean startIdleTrek() {
        logInfo("Selecting Idle");
        tapNear(IDLE_LABEL);
        sleepTask(1_000);
        if (!waitForIdleDialog()) {
            logInfo("Idle did not open a confirm dialog.");
            return false;
        }
        Integer selected = readConfirmCount();
        if (selected == null) {
            selected = readTrekCounterOnce();
            logInfo("Idle dialog is open. The button count was not read. Using the trek counter "
                    + (selected == null ? "unread" : selected) + ".");
        }
        logInfo("Idle Trek dialog is open for " + (selected == null ? "an unread number of" : selected)
                + " treks. Pressing the blue button.");
        tapNear(IDLE_CONFIRM);
        sleepTask(2_000);
        if (!onCityOrWorld()) {
            logInfo("Idle confirm did not leave the trek screen.");
            return false;
        }
        LocalDateTime next = nextCheckAfterSuccessfulTrek(LocalDateTime.now());
        logInfo("Idle Trek started. Treks continue on the city without this profile watching. Next check at "
                + next.format(DATETIME_FORMATTER));
        reschedule(next);
        return true;
    }

    static LocalDateTime nextCheckAfterSuccessfulTrek(LocalDateTime now) {
        return now.plusHours(4);
    }

    private boolean startAutoTrek() {
        logInfo("Selecting Auto");
        tapNear(AUTO_LABEL);
        sleepTask(1_000);
        if (!autoDialogVisible()) {
            logInfo("Auto did not open a confirm dialog.");
            return false;
        }
        Integer selected = readConfirmCount();
        if (selected == null) {
            logInfo("Auto confirm count was not read.");
            return false;
        }
        logInfo("Auto Trek dialog is open for " + selected + " treks. Checking Auto-manage, then the blue button.");
        enableAutoManageCheckbox();
        tapNear(AUTO_CONFIRM);
        sleepTask(1_500);
        if (onCityOrWorld()) {
            logInfo("Auto confirm left the trek screen, so Auto did not stay running there.");
            return false;
        }
        logInfo("Auto Trek stayed on the trek screen.");
        return true;
    }

    private boolean autoDialogVisible() {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        if (frame == null || !TundraTrekControls.hasConfirmFill(ImageConverter.toBufferedImage(frame))) {
            logInfo("Auto dialog has no blue confirm button.");
            return false;
        }
        for (TemplatesEnum checkbox : new TemplatesEnum[] {
                TemplatesEnum.TUNDRA_TREK_CHECK_ACTIVE, TemplatesEnum.TUNDRA_TREK_CHECK_INACTIVE }) {
            if (emuManager.locatePattern(EMULATOR_NUMBER, frame, checkbox, 80).isFound()) {
                return true;
            }
        }
        AreaData area = TundraTrekControls.AUTO_DIALOG_TEXT;
        String text = readRegion(area.topLeft(), area.bottomRight());
        boolean open = TundraTrekControls.isAutoDialogText(text);
        logInfo("Auto dialog OCR '" + text + "' open=" + open);
        return open;
    }

    private boolean labelReads(PointData topLeft, PointData bottomRight, String expected) {
        String text = readRegion(topLeft, bottomRight).toLowerCase();
        boolean matched = text.contains(expected);
        logInfo("Trek control OCR '" + text + "' expected " + expected + " matched=" + matched);
        return matched;
    }

    private boolean waitForIdleDialog() {
        for (int attempt = 1; attempt <= 3; attempt++) {
            if (idleDialogVisible()) {
                return true;
            }
            if (attempt < 3) {
                sleepTask(700);
            }
        }
        return false;
    }

    private boolean idleDialogVisible() {
        String title = readRegion(IDLE_DIALOG_TITLE_TOP_LEFT, IDLE_DIALOG_TITLE_BOTTOM_RIGHT).toLowerCase();
        boolean open = title.contains("idle");
        logInfo("Idle dialog title OCR '" + title + "' open=" + open);
        return open;
    }

    private Integer readConfirmCount() {
        String digits = readDigits(CONFIRM_DIGITS_TOP_LEFT, CONFIRM_DIGITS_BOTTOM_RIGHT);
        String wide = readRegion(CONFIRM_COUNT_TOP_LEFT, CONFIRM_COUNT_BOTTOM_RIGHT);
        Integer selected = parseConfirmCount(digits + " " + wide);
        logInfo("Trek confirm OCR digits='" + digits + "' wide='" + wide + "' count=" + selected);
        return selected;
    }

    static Integer parseConfirmCount(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        Matcher matcher = Pattern.compile("(\\d{1,3})").matcher(text);
        Integer selected = null;
        while (matcher.find()) {
            int value = Integer.parseInt(matcher.group(1));
            if (value > 0 && value <= 200) {
                selected = value;
            }
        }
        return selected;
    }

    static OcrSettingsData confirmDigitSettings() {
        return OcrSettingsData.assembler()
                .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
                .charWhitelist("0123456789")
                .build();
    }

    private String readDigits(PointData topLeft, PointData bottomRight) {
        try {
            String raw = emuManager.readText(EMULATOR_NUMBER, topLeft, bottomRight, confirmDigitSettings());
            return raw == null ? "" : raw.replace('\n', ' ').trim();
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private String readRegion(PointData topLeft, PointData bottomRight) {
        try {
            String raw = emuManager.readText(EMULATOR_NUMBER, topLeft, bottomRight);
            return raw == null ? "" : raw.replace('\n', ' ').trim();
        } catch (RuntimeException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }

    private boolean onCityOrWorld() {
        if (templateSearchHelper.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
            return true;
        }
        return templateSearchHelper.locatePattern(TemplatesEnum.GAME_HOME_WORLD,
                SearchConfigConstants.DEFAULT_SINGLE).isFound();
    }

    private void enableAutoManageCheckbox() {
        if (ensureCheckboxActive()) {
            return;
        }
        logInfo("Checkbox template was not visible. Tapping the Auto-manage box.");
        tapNear(AUTO_MANAGE_CHECKBOX);
        sleepTask(400);
    }

    /**
     * Ensure the Auto-manage checkbox is in the active state.
     */
    private boolean ensureCheckboxActive() {
        // Check if already active
        ImageSearchResultData activeCheck = templateSearchHelper.locatePattern(
                TemplatesEnum.TUNDRA_TREK_CHECK_ACTIVE,
                SearchConfigConstants.SINGLE_WITH_2_RETRIES);

        if (activeCheck.isFound()) {
            logDebug("Checkbox already active");
            return true;
        }

        // Find and click inactive checkbox
        ImageSearchResultData inactiveCheck = templateSearchHelper.locatePattern(
                TemplatesEnum.TUNDRA_TREK_CHECK_INACTIVE,
                SearchConfigConstants.SINGLE_WITH_2_RETRIES);

        if (!inactiveCheck.isFound()) {
            logInfo("Checkbox template was not on the Auto dialog.");
            return false;
        }

        logInfo("Activating checkbox");
        tapInside(inactiveCheck);
        sleepTask(500);

        // Verify activation
        activeCheck = templateSearchHelper.locatePattern(
                TemplatesEnum.TUNDRA_TREK_CHECK_ACTIVE,
                SearchConfigConstants.SINGLE_WITH_2_RETRIES);

        if (activeCheck.isFound()) {
            logDebug("Checkbox successfully activated");
            return true;
        }

        logInfo("Checkbox template did not show active after the tap.");
        return false;
    }

    /**
     * Handle the completion of automation
     */
    private void handleAutomationCompletion() {
        WaitOutcome outcome = waitUntilTrekCounterZero();

        if (outcome.finished) {
            logInfo("Trek completed successfully (0/100). Exiting event.");
            sleepTask(2000);
            pressBack();
            sleepTask(500);
            reschedule(GameTimeUtils.dailyResetTime());
            return;
        }

        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "tundratrek", "auto-timeout", profile);
        // Handle timeout scenarios
        if (!outcome.anyParsed) {
            logInfo("Timeout: No valid OCR readings for " + NO_PARSE_TIMEOUT.toMinutes() + " minutes");
            exitWithDoubleBack();
        } else if (outcome.stagnated) {
            logInfo("Timeout: Counter stagnated for " + STAGNATION_TIMEOUT.toMinutes() + " minute");
            pressBack();
        } else {
            logInfo("Exiting normally after timeout");
            pressBack();
        }

        sleepTask(500);
        holdForRetry(Duration.ofMinutes(10), "Timeout during automation; " + snapshot);
    }

    /**
     * Wait until trek counter reaches 0/100
     */
    private WaitOutcome waitUntilTrekCounterZero() {
        Pattern fractionPattern = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");
        Pattern twoNumbersPattern = Pattern.compile("(\\d{1,3})\\D+(\\d{2,3})");

        int attempts = 0;
        Integer lastValue = null;
        LocalDateTime lastDecreaseAt = null;
        LocalDateTime noParseStart = LocalDateTime.now();
        boolean anyParsed = false;

        while (true) {
            Integer remaining = tryReadTrekCounter(fractionPattern, twoNumbersPattern, attempts);
            LocalDateTime now = LocalDateTime.now();

            if (remaining != null) {
                // Successfully parsed a value
                anyParsed = true;

                if (remaining <= 0) {
                    return new WaitOutcome(true, anyParsed, false);
                }

                // Track decreases
                if (lastValue == null) {
                    lastValue = remaining;
                    lastDecreaseAt = now;
                    logDebug("Initial trek counter: " + remaining);
                } else if (remaining < lastValue) {
                    lastValue = remaining;
                    lastDecreaseAt = now;
                    logDebug("Trek counter decreased to: " + remaining);
                } else if (lastDecreaseAt != null) {
                    // Value hasn't decreased - check for stagnation
                    Duration sinceDecrease = Duration.between(lastDecreaseAt, now);
                    if (sinceDecrease.compareTo(STAGNATION_TIMEOUT) >= 0) {
                        logInfo("Trek counter stagnated at " + remaining + " for " +
                                sinceDecrease.toSeconds() + "s");
                        return new WaitOutcome(false, anyParsed, true);
                    }
                }

                // Reset no-parse timer since we got a value
                noParseStart = now;

            } else {
                // Failed to parse - check no-parse timeout
                logDebug("Trek counter OCR failed (attempt " + attempts + ")");

                Duration sinceNoParse = Duration.between(noParseStart, now);
                if (sinceNoParse.compareTo(NO_PARSE_TIMEOUT) >= 0) {
                    logInfo("No valid OCR for " + sinceNoParse.toMinutes() + " minutes");
                    return new WaitOutcome(false, anyParsed, false);
                }
            }

            attempts++;
            sleepTask(2500);
        }
    }

    /**
     * Attempt to read trek counter using multiple OCR strategies
     */
    private Integer tryReadTrekCounter(Pattern fractionPattern, Pattern twoNumbersPattern, int attempt) {
        for (int[] offset : OCR_REGION_OFFSETS) {
            int dx = offset[0];
            int dy = offset[1];

            PointData p1 = new PointData(
                    TREK_COUNTER_TOP_LEFT.getX() + dx,
                    TREK_COUNTER_TOP_LEFT.getY() + dy);
            PointData p2 = new PointData(
                    TREK_COUNTER_BOTTOM_RIGHT.getX() + dx,
                    TREK_COUNTER_BOTTOM_RIGHT.getY() + dy);

            try {
                String raw = emuManager.readText(EMULATOR_NUMBER, p1, p2);
                String normalized = normalizeOcrText(raw);
                Integer remaining = parseRemaining(raw, normalized, fractionPattern, twoNumbersPattern);

                if (remaining != null) {
                    if (attempt < 5 || attempt % 10 == 0) {
                        logDebug("OCR success (dx=" + dx + ", dy=" + dy + "): '" + raw +
                                "' => " + remaining);
                    }
                    return remaining;
                }
            } catch (Exception e) {
                TaskControlSignals.rethrowControlSignal(e);
                if (attempt < 3) {
                    logDebug("OCR exception at offset (" + dx + "," + dy + "): " + e.getMessage());
                }
            }
        }

        return null;
    }

    /**
     * Read trek counter once (for pre-check)
     */
    private Integer readTrekCounterOnce() {
        Pattern fractionPattern = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");
        Pattern twoNumbersPattern = Pattern.compile("(\\d{1,3})\\D+(\\d{2,3})");

        for (int[] offset : OCR_REGION_OFFSETS) {
            int dx = offset[0];
            int dy = offset[1];

            PointData p1 = new PointData(
                    TREK_COUNTER_TOP_LEFT.getX() + dx,
                    TREK_COUNTER_TOP_LEFT.getY() + dy);
            PointData p2 = new PointData(
                    TREK_COUNTER_BOTTOM_RIGHT.getX() + dx,
                    TREK_COUNTER_BOTTOM_RIGHT.getY() + dy);

            try {
                String raw = emuManager.readText(EMULATOR_NUMBER, p1, p2);
                String normalized = normalizeOcrText(raw);
                Integer remaining = parseRemaining(raw, normalized, fractionPattern, twoNumbersPattern);

                if (remaining != null) {
                    return remaining;
                }
            } catch (Exception ignored) {
                TaskControlSignals.rethrowControlSignal(ignored);
            }
        }

        return null;
    }

    /**
     * Normalize OCR text for better parsing
     */
    private String normalizeOcrText(String text) {
        if (text == null)
            return "";

        return text
                .replace('\n', ' ')
                .replace('\r', ' ')
                .replace('O', '0')
                .replace('o', '0')
                .replace('I', '1')
                .replace('l', '1')
                .replaceAll("\\s+", "")
                .trim();
    }

    /**
     * Parse remaining count from OCR text
     */
    private Integer parseRemaining(String raw, String normalized,
            Pattern fractionPattern, Pattern twoNumbersPattern) {
        // Try fraction pattern on raw
        Integer result = extractBestFraction(raw, fractionPattern);
        if (result != null)
            return result;

        // Try with alternate separators
        if (raw != null) {
            String altRaw = raw
                    .replace(':', '/')
                    .replace(';', '/')
                    .replace('-', '/')
                    .replace('|', '/')
                    .replace('\\', '/');
            result = extractBestFraction(altRaw, fractionPattern);
            if (result != null)
                return result;
        }

        // Try fraction on normalized
        result = extractBestFraction(normalized, fractionPattern);
        if (result != null)
            return result;

        // Try loose two-number pattern
        result = tryTwoNumbersPattern(raw, twoNumbersPattern);
        if (result != null)
            return result;

        result = tryTwoNumbersPattern(normalized, twoNumbersPattern);
        if (result != null)
            return result;

        // Heuristic for "0100" variations
        if (normalized != null &&
                (normalized.matches("^0+/?1?0?0+$") || normalized.matches("^0+100$"))) {
            return 0;
        }

        return null;
    }

    /**
     * Extract best (smallest) numerator from fraction pattern matches
     */
    private Integer extractBestFraction(String text, Pattern fractionPattern) {
        if (text == null)
            return null;

        Matcher matcher = fractionPattern.matcher(text);
        Integer best = null;

        while (matcher.find()) {
            try {
                int numerator = Integer.parseInt(matcher.group(1));
                int denominator = Integer.parseInt(matcher.group(2));

                // Denominator should be around 100 (50-150 range)
                if (denominator < 50 || denominator > 150) {
                    continue;
                }

                if (best == null || numerator < best) {
                    best = numerator;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return best;
    }

    /**
     * Try loose two-numbers pattern
     */
    private Integer tryTwoNumbersPattern(String text, Pattern pattern) {
        if (text == null)
            return null;

        Matcher matcher = pattern.matcher(text);
        if (matcher.find()) {
            try {
                int numerator = Integer.parseInt(matcher.group(1));
                int denominator = Integer.parseInt(matcher.group(2));

                if (denominator >= 50 && denominator <= 150) {
                    return numerator;
                }
            } catch (NumberFormatException ignored) {
            }
        }

        return null;
    }

    /**
     * Exit with double back button press
     */
    private void exitWithDoubleBack() {
        pressBack();
        sleepTask(300);
        pressBack();
        sleepTask(300);
    }

    /**
     * Reschedule task with delay and reason
     */
    private void holdForRetry(Duration delay, String reason) {
        LocalDateTime nextExecution = LocalDateTime.now().plus(delay);
        reschedule(nextExecution);
        logWarning(reason + ". Rescheduling for " + nextExecution);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }
}
