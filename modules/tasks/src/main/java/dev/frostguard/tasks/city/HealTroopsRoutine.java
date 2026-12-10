package dev.frostguard.tasks.city;

import java.time.LocalDateTime;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Heals wounded troops at the Infirmary after Research Center centering.
 * Free-speedup path only; gem-paid heal is unsupported in v1.
 */
public class HealTroopsRoutine extends DelayedTask {

    // Matches the Infirmary roof/body to the upper-right of the centered Research Center
    // (confirmed on 2026-12-09 heal-control-miss frames and shared with ExpertsRomulusTagRoutine).
    private static final AreaData INFIRMARY_TAP_AREA = AreaData.of(488, 410, 550, 450);
    private static final AreaData HEAL_LABEL_PRIMARY = AreaData.of(432, 895, 536, 931);
    private static final AreaData HEAL_LABEL_ALTERNATE = AreaData.of(377, 918, 456, 957);
    private static final PointData HEAL_TAP_PRIMARY = new PointData(477, 845);
    private static final PointData HEAL_TAP_ALTERNATE = new PointData(413, 875);
    private static final AreaData WOUNDED_COUNT_OCR = AreaData.of(361, 161, 601, 206);
    private static final AreaData FREE_SPEEDUP_OCR = AreaData.of(596, 333, 637, 367);
    private static final PointData FREE_SPEEDUP_TAP = new PointData(79, 1192);
    private static final PointData CONFIRM_HEAL_TAP = new PointData(617, 1187);
    private static final PointData POST_CONFIRM_TAP = new PointData(356, 571);

    private static final long CAMERA_MOVE_SETTLE_MS = 1_500L;
    private static final long BUILDING_SETTLE_MS = 2_500L;
    private static final long HEAL_PANEL_POLL_DELAY_MS = 1_000L;
    private static final int MAX_HEAL_PANEL_ATTEMPTS = 3;
    private static final long ACTION_SETTLE_MS = 700L;
    private static final int UNKNOWN_RETRY_MINUTES = 5;
    private static final int DEFAULT_INTERVAL_MINUTES = 60;
    private static final int DEFAULT_IDLE_HOURS = 8;

    public HealTroopsRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        MilitaryBuildingSchedule.VisitOutcome outcome = visitInfirmary();
        finish(outcome);
    }

    private MilitaryBuildingSchedule.VisitOutcome visitInfirmary() {
        if (!navigationHelper.navigateToSidebarDestination(SidebarDestination.RESEARCH_CENTER)) {
            logWarning("Heal Troops could not reach Research Center.");
            capture("research-center-miss");
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        // Wait for the sidebar camera flight to finish centering Research Center before tapping Infirmary.
        sleepTask(CAMERA_MOVE_SETTLE_MS);

        if (!openInfirmaryAndHealPanel()) {
            logWarning("Heal Troops could not confirm a Heal control on the Infirmary.");
            capture("heal-control-miss");
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }
        sleepTask(ACTION_SETTLE_MS);

        String wounded = readOcr(WOUNDED_COUNT_OCR, CommonOCRSettings.COUNT_TEXT_SETTINGS);
        if (MilitaryBuildingSchedule.startsWithZero(wounded)) {
            logInfo("Heal Troops found no wounded troops (OCR '" + safe(wounded) + "').");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.IDLE;
        }
        if (wounded == null || wounded.isBlank()) {
            logWarning("Heal Troops wounded count OCR was unreadable.");
            capture("wounded-count-unreadable");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        String freeSpeedup = readOcr(FREE_SPEEDUP_OCR, CommonOCRSettings.COUNT_TEXT_SETTINGS);
        if (MilitaryBuildingSchedule.startsWithParenZero(freeSpeedup)) {
            logInfo("Heal Troops free-speedup slot empty; tapping free path.");
            tapNear(FREE_SPEEDUP_TAP, 3);
            sleepTask(ACTION_SETTLE_MS);
        } else {
            logInfo("Heal Troops skipping free-speedup path (OCR '" + safe(freeSpeedup) + "').");
        }

        tapNear(CONFIRM_HEAL_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);
        tapNear(POST_CONFIRM_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);
        logInfo("Heal Troops heal action dispatched.");
        return MilitaryBuildingSchedule.VisitOutcome.ACTION_DISPATCHED;
    }

    private boolean openInfirmaryAndHealPanel() {
        tapInside(INFIRMARY_TAP_AREA);
        sleepTask(BUILDING_SETTLE_MS);

        for (int attempt = 1; attempt <= MAX_HEAL_PANEL_ATTEMPTS; attempt++) {
            if (openHealPanel()) {
                return true;
            }
            if (attempt == 1) {
                // First tap can be absorbed dismissing the Research Center selection/hint hand.
                tapInside(INFIRMARY_TAP_AREA);
                sleepTask(BUILDING_SETTLE_MS);
            } else if (attempt < MAX_HEAL_PANEL_ATTEMPTS) {
                sleepTask(HEAL_PANEL_POLL_DELAY_MS);
            }
        }
        return false;
    }

    private boolean openHealPanel() {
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

    private void finish(MilitaryBuildingSchedule.VisitOutcome outcome) {
        int interval = intConfig(ConfigurationKeyEnum.HEAL_TROOPS_INTERVAL_MINUTES_INT, DEFAULT_INTERVAL_MINUTES);
        int idleHours = intConfig(ConfigurationKeyEnum.HEAL_TROOPS_IDLE_HOURS_INT, DEFAULT_IDLE_HOURS);
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decide(
                outcome, interval, idleHours, UNKNOWN_RETRY_MINUTES);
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
            logDebug("Heal Troops OCR unavailable: " + exception.getMessage());
            return "";
        }
    }

    private void capture(String situation) {
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "heal", situation,
                emuManager.peekLastFrame(EMULATOR_NUMBER));
        if (!snapshot.isBlank()) {
            logWarning("Heal Troops diagnostic: " + snapshot);
        }
    }

    private static String safe(String text) {
        return text == null ? "" : text.trim();
    }
}
