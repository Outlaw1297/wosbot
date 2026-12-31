package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.function.BiFunction;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.OverviewPanel;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Heals wounded troops at the Infirmary after Research Center centering.
 * Uses the timed Heal button only; gem-paid heal is unsupported.
 */
public class HealTroopsRoutine extends DelayedTask {

    // Custom Heal task + docs/task/heal-troops.md: after Research Center, tap Infirmary at (436, 394).
    // Chief's House sits up-right of that building; east offsets open Chief Order instead.
    private static final AreaData INFIRMARY_TAP_AREA = AreaData.of(416, 374, 456, 414);
    private static final AreaData[] INFIRMARY_TAP_ALTERNATES = {
            AreaData.of(400, 360, 440, 400),
            AreaData.of(430, 390, 470, 430)
    };
    private static final AreaData CHIEF_ORDER_HEADER_OCR = AreaData.of(180, 10, 540, 80);
    // Detail pages title the order itself ("Rush Job") and keep "Chief Order Effect" in the body.
    private static final AreaData CHIEF_ORDER_BODY_OCR = AreaData.of(120, 320, 600, 780);
    private static final AreaData HEAL_MISS_DIAGNOSTIC_OCR = AreaData.of(100, 0, 620, 200);
    private static final AreaData HEAL_LABEL_PRIMARY = AreaData.of(432, 895, 536, 931);
    private static final AreaData HEAL_LABEL_ALTERNATE = AreaData.of(377, 918, 456, 957);
    /**
     * City radial under a selected Infirmary. Idle is Details|Heal; busy adds Finish|Speedup
     * (OCR must cover the wider 4-hex strip).
     */
    private static final AreaData HEAL_RADIAL_OCR = AreaData.of(180, 680, 640, 940);
    /*
     * Busy Infirmary evidence, measured on twelve 17 Dec 2026 frames of a selected,
     * healing Infirmary. One OCR pass over HEAL_RADIAL_OCR read nothing on any of
     * them, so each caption is read on its own. The Research Center menu shows
     * Finish and Speedup in the same places, so the "Infirmary" title or the Heal
     * caption must also be present.
     */
    private static final AreaData INFIRMARY_TITLE_OCR = AreaData.of(300, 528, 450, 565);
    private static final AreaData[] BUSY_RADIAL_CAPTIONS = {
            AreaData.of(150, 860, 240, 890),  // Details
            AreaData.of(255, 925, 345, 958),  // Finish
            AreaData.of(360, 925, 475, 958),  // Speedup
            InfirmaryScreen.BUSY_HEAL_CAPTION
    };
    /**
     * Heal progress bar under the syringe. Digits straddle the green fill and the
     * black track; this band read all twelve countdowns with plain digit OCR.
     */
    private static final AreaData HEAL_BUSY_TIMER_OCR = AreaData.of(325, 632, 435, 659);
    private static final OcrSettingsData HEAL_BUSY_TIMER_SETTINGS = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .build();
    private static final OcrSettingsData HEAL_BUSY_TIMER_ISOLATED_SETTINGS = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .isolateForeground(true)
            .targetColor(java.awt.Color.WHITE)
            .build();
    private static final PointData HEAL_TAP_PRIMARY = new PointData(477, 845);
    private static final PointData HEAL_TAP_ALTERNATE = new PointData(413, 875);
    /** Rightmost hex when Finish/Speedup push Heal further right on a busy Infirmary. */
    private static final PointData HEAL_TAP_BUSY = new PointData(530, 820);
    private static final AreaData WOUNDED_COUNT_OCR = AreaData.of(361, 161, 601, 206);
    /** Timed Heal button on the Heal Injured panel, right of the gem-paid Finish button. */
    private static final PointData CONFIRM_HEAL_TAP = new PointData(517, 1187);
    private static final PointData POST_CONFIRM_TAP = new PointData(356, 571);
    /** In-game back control on Chief Order shelf/detail (avoids over-popping to Android back). */
    private static final PointData CHIEF_ORDER_UI_BACK = new PointData(48, 48);
    private static final PointData[][] CHIEF_ORDER_SHELF_NAMEPLATES = {
            {new PointData(105, 448), new PointData(340, 500)},
            {new PointData(375, 448), new PointData(620, 500)},
            {new PointData(105, 762), new PointData(340, 824)},
            {new PointData(375, 762), new PointData(620, 824)},
            {new PointData(105, 1086), new PointData(340, 1148)},
            {new PointData(375, 1086), new PointData(620, 1148)}
    };
    private static final OcrSettingsData CHIEF_ORDER_SHELF_NAMEPLATE_OCR = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
            .build();

    private static final long CAMERA_MOVE_SETTLE_MS = 1_500L;
    private static final long BUILDING_SETTLE_MS = 2_500L;
    private static final long HEAL_PANEL_POLL_DELAY_MS = 1_000L;
    private static final int MAX_HEAL_PANEL_ATTEMPTS = 3;
    private static final long ACTION_SETTLE_MS = 700L;
    private static final int UNKNOWN_RETRY_MINUTES = 5;
    private static final int DEFAULT_INTERVAL_MINUTES = 60;
    private static final int DEFAULT_IDLE_HOURS = 8;

    /** Set when Infirmary is already healing; used to schedule past the countdown. */
    private Duration busyRemaining;
    private boolean upgrading;

    public HealTroopsRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    private enum InfirmaryOpenResult {
        PANEL_OPEN,
        BUSY,
        MISS
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        busyRemaining = null;
        upgrading = false;
        MilitaryBuildingSchedule.VisitOutcome outcome = visitInfirmary();
        finish(outcome);
    }

    private MilitaryBuildingSchedule.VisitOutcome visitInfirmary() {
        return visitInfirmary(true);
    }

    private MilitaryBuildingSchedule.VisitOutcome visitInfirmary(boolean allowQuitResetRetry) {
        // Ensure we start from the city Home screen so a prior overlay (such as Chief Order)
        // cannot absorb sidebar navigation or Infirmary taps.
        resetToCityHome("start");

        if (!navigationHelper.centerOnResearchCenter()) {
            logWarning("Heal Troops could not reach Research Center.");
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        // Wait for the sidebar camera flight to finish centering Research Center before tapping Infirmary.
        sleepTask(CAMERA_MOVE_SETTLE_MS);

        InfirmaryOpenResult opened = openInfirmaryAndHealPanel();
        if (opened == InfirmaryOpenResult.BUSY) {
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.BUSY;
        }
        if (opened == InfirmaryOpenResult.MISS) {
            String diagnostic = safe(readOcr(HEAL_MISS_DIAGNOSTIC_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS));
            logWarning("Heal Troops could not confirm a Heal control on the Infirmary."
                    + " headerOcr='" + diagnostic + "'");
            // Dismiss overlays without Back-spamming a bare Home into "Quit game?".
            dismissChiefOrderIfOpen();
            boolean quitRaised = navigationHelper.dismissQuitGameDialogIfPresent();
            if (quitRaised && allowQuitResetRetry) {
                logWarning("Heal Troops hit Quit-game dialog after Infirmary miss; "
                        + "cancelling and resetting to city Home for one retry.");
                resetToCityHome("quit-reset");
                return visitInfirmary(false);
            }
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }
        sleepTask(ACTION_SETTLE_MS);
        if (!awaitHealPanel()) {
            logWarning("Heal Troops did not open the Heal Injured panel.");
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        String wounded = readOcr(WOUNDED_COUNT_OCR, CommonOCRSettings.COUNT_TEXT_SETTINGS);
        if (MilitaryBuildingSchedule.startsWithZero(wounded)) {
            logInfo("Heal Troops found no wounded troops (OCR '" + safe(wounded) + "').");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.IDLE;
        }
        if (wounded == null || wounded.isBlank()) {
            logWarning("Heal Troops wounded count OCR was unreadable.");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        String confirm = readOcr(InfirmaryScreen.CONFIRM_LABEL, LeftMenuTextSettings.WHITE_SETTINGS);
        if (!InfirmaryScreen.isHealLabel(confirm)) {
            if (upgrading) {
                // Healing already running during an upgrade replaces the Heal button.
                logInfo("Heal Troops found no Heal button while the Infirmary upgrades (OCR '"
                        + safe(confirm) + "'); waiting for the current heal.");
                pressBack();
                sleepTask(ACTION_SETTLE_MS);
                return MilitaryBuildingSchedule.VisitOutcome.BUSY;
            }
            logWarning("Heal Troops could not confirm the Heal button (OCR '" + safe(confirm) + "').");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        tapNear(CONFIRM_HEAL_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);
        if (healPanelOpen()) {
            sleepTask(HEAL_PANEL_POLL_DELAY_MS);
            if (healPanelOpen()) {
                logWarning("Heal Troops Heal Injured panel stayed open after confirming.");
                pressBack();
                sleepTask(ACTION_SETTLE_MS);
                return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
            }
        }
        tapNear(POST_CONFIRM_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);
        logInfo("Heal Troops heal action dispatched.");
        return MilitaryBuildingSchedule.VisitOutcome.ACTION_DISPATCHED;
    }

    private InfirmaryOpenResult openInfirmaryAndHealPanel() {
        AreaData[] taps = new AreaData[1 + INFIRMARY_TAP_ALTERNATES.length];
        taps[0] = INFIRMARY_TAP_AREA;
        System.arraycopy(INFIRMARY_TAP_ALTERNATES, 0, taps, 1, INFIRMARY_TAP_ALTERNATES.length);

        for (int tapIndex = 0; tapIndex < taps.length; tapIndex++) {
            if (tapIndex > 0) {
                // A tap can throw the camera far from Research Center, so every
                // alternate offset starts from a freshly centered view.
                logInfo("Heal Troops did not select the Infirmary; recentering on Research Center for attempt "
                        + (tapIndex + 1) + "/" + taps.length + ".");
                OverviewPanel.closeIfOpen(emuManager, EMULATOR_NUMBER);
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME, this::checkPreemption);
                if (!recenterResearchCenter()) {
                    return InfirmaryOpenResult.MISS;
                }
            }
            OverviewPanel.closeIfOpen(emuManager, EMULATOR_NUMBER);
            tapInside(taps[tapIndex]);
            sleepTask(BUILDING_SETTLE_MS);

            // Busy (Finish/Speedup or syringe timer) must win over tapping Heal again.
            // Idle Infirmary radial (Details/Heal) must still win over Chief Order false
            // positives from the map-access book on Chief's House.
            InfirmaryOpenResult result = inspectSelectedInfirmary();
            if (result != InfirmaryOpenResult.MISS) {
                return result;
            }
            if (abortInfirmaryTapForChiefOrder()) {
                continue;
            }

            sleepTask(HEAL_PANEL_POLL_DELAY_MS);
            result = inspectSelectedInfirmary();
            if (result != InfirmaryOpenResult.MISS) {
                return result;
            }
            if (tapIndex == 0 && !OverviewPanel.closeIfOpen(emuManager, EMULATOR_NUMBER)) {
                // First tap can be absorbed dismissing the Research Center selection/hint hand.
                tapInside(taps[tapIndex]);
                sleepTask(BUILDING_SETTLE_MS);
                result = inspectSelectedInfirmary();
                if (result != InfirmaryOpenResult.MISS) {
                    return result;
                }
                abortInfirmaryTapForChiefOrder();
            }
        }
        return InfirmaryOpenResult.MISS;
    }

    private InfirmaryOpenResult inspectSelectedInfirmary() {
        InfirmaryOpenResult busy = inspectBusyInfirmary();
        if (busy != InfirmaryOpenResult.MISS) {
            return busy;
        }
        return openHealPanel() ? InfirmaryOpenResult.PANEL_OPEN : InfirmaryOpenResult.MISS;
    }

    /**
     * Busy Infirmary: Finish/Speedup/Heal hexes with a healing or upgrade progress bar.
     * Healing waits for its countdown; an upgrading Infirmary can still heal.
     */
    private InfirmaryOpenResult inspectBusyInfirmary() {
        String infirmaryText = infirmaryRadialText(this::readOcr);
        if (!isInfirmaryText(infirmaryText)) {
            return InfirmaryOpenResult.MISS;
        }
        String timerText = busyCountdown(this::readOcr);
        if (!isBusyInfirmaryEvidence(infirmaryText, timerText)) {
            return InfirmaryOpenResult.MISS;
        }
        if (TrainingCampBusyRead.fullClock(timerText) == null
                && InfirmaryScreen.progress(captureFrame()) == InfirmaryScreen.Progress.UPGRADING) {
            String heal = readOcr(InfirmaryScreen.BUSY_HEAL_CAPTION, LeftMenuTextSettings.WHITE_SETTINGS);
            if (InfirmaryScreen.isHealLabel(heal)) {
                logInfo("Heal Troops Infirmary is upgrading; opening Heal.");
                upgrading = true;
                tapNear(HEAL_TAP_BUSY, 3);
                return InfirmaryOpenResult.PANEL_OPEN;
            }
        }
        busyRemaining = TrainingCampBusyRead.fullClock(timerText);
        logInfo("Heal Troops Infirmary already healing"
                + (busyRemaining == null ? " (countdown unread)" : " (" + busyRemaining + ")")
                + "; radialOcr='" + safe(infirmaryText) + "' timerOcr='" + safe(timerText) + "'.");
        return InfirmaryOpenResult.BUSY;
    }

    private boolean awaitHealPanel() {
        for (int attempt = 0; attempt < MAX_HEAL_PANEL_ATTEMPTS; attempt++) {
            if (attempt > 0) {
                sleepTask(HEAL_PANEL_POLL_DELAY_MS);
            }
            if (healPanelOpen()) {
                return true;
            }
        }
        return false;
    }

    private boolean healPanelOpen() {
        return InfirmaryScreen.isPanelTitle(
                readOcr(InfirmaryScreen.PANEL_TITLE, LeftMenuTextSettings.WHITE_SETTINGS));
    }

    private BufferedImage captureFrame() {
        try {
            return ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER));
        } catch (RuntimeException exception) {
            TaskControlSignals.rethrowControlSignal(exception);
            logDebug("Heal Troops frame unavailable: " + exception.getMessage());
            return null;
        }
    }

    /** Chief Order absorbs Infirmary taps. The next attempt recenters Research Center. */
    private boolean abortInfirmaryTapForChiefOrder() {
        if (!isChiefOrderOpen()) {
            return false;
        }
        logWarning("Heal Troops Infirmary tap opened Chief Order instead; dismissing and trying an alternate tap.");
        dismissChiefOrderIfOpen();
        sleepTask(ACTION_SETTLE_MS);
        return true;
    }

    private boolean recenterResearchCenter() {
        navigationHelper.dismissQuitGameDialogIfPresent();
        if (!navigationHelper.centerOnResearchCenter()) {
            return false;
        }
        sleepTask(CAMERA_MOVE_SETTLE_MS);
        return true;
    }

    private boolean openHealPanel() {
        String radial = readOcr(HEAL_RADIAL_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (MilitaryBuildingSchedule.containsIgnoreCase(radial, "heal")) {
            // Busy 4-hex strip places Heal further right than the idle Details|Heal layout.
            if (isBusyRadialText(radial)) {
                tapNear(HEAL_TAP_BUSY, 3);
            } else {
                tapNear(HEAL_TAP_PRIMARY, 3);
            }
            return true;
        }
        String primary = readOcr(HEAL_LABEL_PRIMARY, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (MilitaryBuildingSchedule.containsIgnoreCase(primary, "heal")) {
            tapNear(HEAL_TAP_PRIMARY, 3);
            return true;
        }
        String alternate = readOcr(HEAL_LABEL_ALTERNATE, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (MilitaryBuildingSchedule.containsIgnoreCase(alternate, "heal")) {
            tapNear(HEAL_TAP_ALTERNATE, 3);
            return true;
        }
        return false;
    }

    private boolean isChiefOrderOpen() {
        // Chief Order covers the city, so a visible map toggle rules it out cheaply.
        if (templateSearchHelper.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
            return false;
        }
        if (looksLikeInfirmaryRadial()) {
            return false;
        }
        String header = readOcr(CHIEF_ORDER_HEADER_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (isChiefOrderHeaderText(header)) {
            return true;
        }
        // Overnight heal misses landed on order DETAIL pages titled "Rush Job" / similar,
        // where the shelf header "Chief Order" is absent. Detect the detail body instead.
        String body = readOcr(CHIEF_ORDER_BODY_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (isChiefOrderDetailText(body)) {
            return true;
        }
        if (isChiefOrderDetailText(header)) {
            return true;
        }
        if (isChiefOrderShelfByNameplates()) {
            return true;
        }
        return locateChiefOrderOverlayTemplate();
    }

    /** Selected Infirmary on city Home: "Infirmary" tag plus Details/Heal (or busy) hexes. */
    private boolean looksLikeInfirmaryRadial() {
        String radial = readOcr(HEAL_RADIAL_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        if (MilitaryBuildingSchedule.containsIgnoreCase(radial, "heal")
                || MilitaryBuildingSchedule.containsIgnoreCase(radial, "details")
                || MilitaryBuildingSchedule.containsIgnoreCase(radial, "infirm")
                || isBusyRadialText(radial)) {
            return true;
        }
        String header = readOcr(HEAL_MISS_DIAGNOSTIC_OCR, CommonOCRSettings.BUTTON_LABEL_SETTINGS);
        return MilitaryBuildingSchedule.containsIgnoreCase(header, "infirm");
    }

    static boolean isBusyRadialText(String radialText) {
        if (radialText == null || radialText.isBlank()) {
            return false;
        }
        String normalized = radialText.toLowerCase(java.util.Locale.ROOT);
        return normalized.contains("speedup")
                || normalized.contains("speed up")
                || normalized.contains("finish");
    }

    /**
     * The selected building must be the Infirmary (title or Heal caption), and it must
     * show Finish/Speedup or a full countdown. Research Center also offers
     * Finish/Speedup at the same positions, so those captions alone are not enough.
     */
    static boolean isBusyInfirmaryEvidence(String infirmaryText, String countdownText) {
        return isInfirmaryText(infirmaryText)
                && (isBusyRadialText(infirmaryText) || TrainingCampBusyRead.fullClock(countdownText) != null);
    }

    private static boolean isInfirmaryText(String text) {
        return MilitaryBuildingSchedule.containsIgnoreCase(text, "infirm")
                || MilitaryBuildingSchedule.containsIgnoreCase(text, "heal");
    }

    /** Title plus each caption of the selected building's radial, joined for matching. */
    static String infirmaryRadialText(BiFunction<AreaData, OcrSettingsData, String> ocr) {
        // White isolation reads the title reliably; the button-label preset often garbles it.
        StringBuilder text = new StringBuilder(safe(ocr.apply(INFIRMARY_TITLE_OCR, LeftMenuTextSettings.WHITE_SETTINGS)));
        for (AreaData caption : BUSY_RADIAL_CAPTIONS) {
            text.append(' ').append(safe(ocr.apply(caption, CommonOCRSettings.BUTTON_LABEL_SETTINGS)));
        }
        return text.toString().trim();
    }

    /** Plain digit read first; white isolation only when that is not a full clock. */
    static String busyCountdown(BiFunction<AreaData, OcrSettingsData, String> ocr) {
        String plain = safe(ocr.apply(HEAL_BUSY_TIMER_OCR, HEAL_BUSY_TIMER_SETTINGS));
        if (TrainingCampBusyRead.fullClock(plain) != null) {
            return plain;
        }
        return safe(ocr.apply(HEAL_BUSY_TIMER_OCR, HEAL_BUSY_TIMER_ISOLATED_SETTINGS));
    }

    private boolean isChiefOrderShelfByNameplates() {
        for (PointData[] plate : CHIEF_ORDER_SHELF_NAMEPLATES) {
            String caption = readOcr(
                    AreaData.of(plate[0].getX(), plate[0].getY(), plate[1].getX(), plate[1].getY()),
                    CHIEF_ORDER_SHELF_NAMEPLATE_OCR);
            if (isChiefOrderShelfCaption(caption)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Overlay-only templates. {@code CHIEF_ORDER_MENU_BUTTON} is the city-map access
     * icon on Chief's House and stays visible while Infirmary is selected — do not
     * treat it as the overlay.
     */
    private boolean locateChiefOrderOverlayTemplate() {
        try {
            return templateSearchHelper.locatePattern(
                    TemplatesEnum.CHIEF_ORDER_ENACT_BUTTON,
                    SearchConfigConstants.DEFAULT_SINGLE).isFound();
        } catch (RuntimeException ignored) {
            return false;
        }
    }

    private void dismissChiefOrderIfOpen() {
        for (int attempt = 0; attempt < 6 && isChiefOrderOpen(); attempt++) {
            tapNear(CHIEF_ORDER_UI_BACK, 5);
            sleepTask(ACTION_SETTLE_MS);
            if (!isChiefOrderOpen()) {
                continue;
            }
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
        }
    }

    /** City Home is the required Heal launch point; dismiss quit/Chief Order first. */
    private void resetToCityHome(String reason) {
        navigationHelper.dismissQuitGameDialogIfPresent();
        dismissChiefOrderIfOpen();
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME, this::checkPreemption);
        logDebug("Heal Troops city Home ready (" + reason + ").");
    }

    static boolean isChiefOrderHeaderText(String headerText) {
        if (headerText == null || headerText.isBlank()) {
            return false;
        }
        String normalized = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("chieforder") || normalized.contains("chieford");
    }

    static boolean isChiefOrderDetailText(String bodyText) {
        if (bodyText == null || bodyText.isBlank()) {
            return false;
        }
        String normalized = bodyText.toLowerCase(java.util.Locale.ROOT);
        String compact = normalized.replaceAll("[^a-z]", "");
        if (compact.equals("rushjob")
                || compact.equals("comprehensivecare")
                || compact.equals("urgentmobilization")
                || compact.equals("productivityday")
                || compact.equals("crunchtime")
                || compact.equals("doubletime")
                || compact.equals("advancedtraining")
                || compact.equals("dawnalliancecommendation")) {
            return true;
        }
        if (normalized.contains("chief order effect") || normalized.contains("chieforder effect")) {
            return true;
        }
        // Detail pages keep cooldown copy under the order description.
        if (normalized.contains("on cooldown") && (normalized.contains("rush job")
                || normalized.contains("comprehensive care")
                || normalized.contains("urgent mobilization")
                || normalized.contains("productivity day")
                || normalized.contains("double time")
                || normalized.contains("crunch time")
                || normalized.contains("advanced training")
                || normalized.contains("festivities")
                || normalized.contains("dawn alliance"))) {
            return true;
        }
        return false;
    }

    /** Nameplates under shelf books (stylized header OCR often misses "Chief Order"). */
    static boolean isChiefOrderShelfCaption(String caption) {
        if (caption == null || caption.isBlank()) {
            return false;
        }
        String normalized = caption.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]+", " ");
        if (normalized.contains("rush")
                || normalized.contains("comprehen")
                || normalized.contains("urgent")
                || normalized.contains("productivity")
                || normalized.contains("crunch")
                || normalized.contains("double")
                || normalized.contains("advanced")
                || normalized.contains("dawn")
                || normalized.contains("commend")
                || normalized.contains("festivit")) {
            return true;
        }
        return normalized.contains("mobiliz") || normalized.contains("training");
    }

    private void finish(MilitaryBuildingSchedule.VisitOutcome outcome) {
        int interval = intConfig(ConfigurationKeyEnum.HEAL_TROOPS_INTERVAL_MINUTES_INT, DEFAULT_INTERVAL_MINUTES);
        int idleHours = intConfig(ConfigurationKeyEnum.HEAL_TROOPS_IDLE_HOURS_INT, DEFAULT_IDLE_HOURS);
        MilitaryBuildingSchedule.ScheduleDecision decision = outcome == MilitaryBuildingSchedule.VisitOutcome.BUSY
                ? MilitaryBuildingSchedule.decideBusy(busyRemaining, interval)
                : MilitaryBuildingSchedule.decide(outcome, interval, idleHours, UNKNOWN_RETRY_MINUTES);
        LocalDateTime next = MilitaryBuildingSchedule.nextRun(decision, LocalDateTime.now());
        logInfo("Heal Troops visit " + decision.outcome() + "; " + decision.reason()
                + ". Next check at " + next.format(DATETIME_FORMATTER) + ".");
        reschedule(next);
    }

    private int intConfig(ConfigurationKeyEnum key, int fallback) {
        try {
            Integer value = profile.getConfig(key, Integer.class);
            return value == null ? fallback : value;
        } catch (RuntimeException ignored) {
            return fallback;
        }
    }

    private String readOcr(AreaData area, OcrSettingsData settings) {
        try {
            return emuManager.readText(
                    EMULATOR_NUMBER,
                    area.topLeft(),
                    area.bottomRight(),
                    settings,
                    false);
        } catch (OcrException | java.io.IOException | RuntimeException exception) {
            TaskControlSignals.rethrowControlSignal(exception);
            logDebug("Heal Troops OCR unavailable: " + exception.getMessage());
            return "";
        }
    }

    private static String safe(String text) {
        return text == null ? "" : text.trim();
    }
}
