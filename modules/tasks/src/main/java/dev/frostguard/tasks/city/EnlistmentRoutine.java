package dev.frostguard.tasks.city;

import java.time.LocalDateTime;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.OverviewPanel;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Enlists available survivors at the Enlistment Office after Research Center
 * centering. Free-speedup path only; gem-paid enlist is unsupported in v1.
 */
public class EnlistmentRoutine extends DelayedTask {

    private static final AreaData ENLISTMENT_OFFICE_TAP = AreaData.of(284, 302, 296, 314);
    private static final AreaData AVAILABLE_COUNT_OCR = AreaData.of(338, 305, 565, 333);
    private static final AreaData ENLIST_LABEL_OCR = AreaData.of(259, 722, 464, 764);
    private static final PointData ENLIST_TAP = new PointData(391, 725);
    private static final PointData OPEN_CONFIRM_TAP = new PointData(414, 1165);
    private static final AreaData FREE_SPEEDUP_OCR = AreaData.of(585, 346, 622, 377);
    private static final PointData FREE_SPEEDUP_TAP = new PointData(85, 1192);
    private static final PointData CONFIRM_ENLIST_TAP = new PointData(487, 1192);

    private static final long CAMERA_MOVE_SETTLE_MS = 1_500L;
    private static final long BUILDING_SETTLE_MS = 2_500L;
    private static final long ACTION_SETTLE_MS = 700L;
    private static final int UNKNOWN_RETRY_MINUTES = 5;
    private static final int DEFAULT_INTERVAL_MINUTES = 60;
    private static final int DEFAULT_IDLE_HOURS = 8;

    public EnlistmentRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        MilitaryBuildingSchedule.VisitOutcome outcome = visitEnlistmentOffice();
        finish(outcome);
    }

    private MilitaryBuildingSchedule.VisitOutcome visitEnlistmentOffice() {
        if (!navigationHelper.centerOnResearchCenter()) {
            warnWithCapture("Enlistment could not reach Research Center.", "research-center-miss");
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        String available = openEnlistmentOffice();
        if (available == null || available.isBlank()) {
            // The office tap can throw the camera far from Research Center.
            logInfo("Enlistment Office did not open; recentering on Research Center for one retry.");
            OverviewPanel.closeIfOpen(emuManager, EMULATOR_NUMBER);
            navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME, this::checkPreemption);
            if (navigationHelper.centerOnResearchCenter()) {
                available = openEnlistmentOffice();
            }
        }
        if (MilitaryBuildingSchedule.startsWithZero(available)) {
            logInfo("Enlistment found nobody to enlist (OCR '" + safe(available) + "').");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.IDLE;
        }
        if (available == null || available.isBlank()) {
            warnWithCapture("Enlistment available-count OCR was unreadable.", "available-count-unreadable");
            pressBack();
            sleepTask(ACTION_SETTLE_MS);
            return MilitaryBuildingSchedule.VisitOutcome.UNKNOWN;
        }

        String enlistLabel = readOcr(ENLIST_LABEL_OCR);
        if (MilitaryBuildingSchedule.containsIgnoreCase(enlistLabel, "enlist")) {
            tapNear(ENLIST_TAP, 3);
            sleepTask(ACTION_SETTLE_MS);
        } else {
            logInfo("Enlistment label missing (OCR '" + safe(enlistLabel)
                    + "'); continuing to confirm controls.");
        }

        tapNear(OPEN_CONFIRM_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);

        String freeSpeedup = readOcr(FREE_SPEEDUP_OCR);
        if (MilitaryBuildingSchedule.startsWithParenZero(freeSpeedup)) {
            logInfo("Enlistment free-speedup slot empty; tapping free path.");
            tapNear(FREE_SPEEDUP_TAP, 3);
            sleepTask(ACTION_SETTLE_MS);
        } else {
            logInfo("Enlistment skipping free-speedup path (OCR '" + safe(freeSpeedup) + "').");
        }

        tapNear(CONFIRM_ENLIST_TAP, 3);
        sleepTask(ACTION_SETTLE_MS);
        pressBack();
        sleepTask(ACTION_SETTLE_MS);
        logInfo("Enlistment action dispatched.");
        return MilitaryBuildingSchedule.VisitOutcome.ACTION_DISPATCHED;
    }

    private String openEnlistmentOffice() {
        // Wait for the sidebar camera flight to finish centering Research Center before tapping Enlistment Office.
        sleepTask(CAMERA_MOVE_SETTLE_MS);
        OverviewPanel.closeIfOpen(emuManager, EMULATOR_NUMBER);

        tapInside(ENLISTMENT_OFFICE_TAP);
        sleepTask(BUILDING_SETTLE_MS);

        String available = readOcr(AVAILABLE_COUNT_OCR);
        if (available == null || available.isBlank()) {
            // First tap can be absorbed dismissing the Research Center selection/Speedup hand.
            tapInside(ENLISTMENT_OFFICE_TAP);
            sleepTask(BUILDING_SETTLE_MS);
            available = readOcr(AVAILABLE_COUNT_OCR);
        }
        return available;
    }

    private void finish(MilitaryBuildingSchedule.VisitOutcome outcome) {
        int interval = intConfig(ConfigurationKeyEnum.ENLISTMENT_INTERVAL_MINUTES_INT, DEFAULT_INTERVAL_MINUTES);
        int idleHours = intConfig(ConfigurationKeyEnum.ENLISTMENT_IDLE_HOURS_INT, DEFAULT_IDLE_HOURS);
        MilitaryBuildingSchedule.ScheduleDecision decision = MilitaryBuildingSchedule.decide(
                outcome, interval, idleHours, UNKNOWN_RETRY_MINUTES);
        LocalDateTime next = MilitaryBuildingSchedule.nextRun(decision, LocalDateTime.now());
        logInfo("Enlistment visit " + decision.outcome() + "; " + decision.reason()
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

    private String readOcr(AreaData area) {
        try {
            return emuManager.readText(
                    EMULATOR_NUMBER,
                    area.topLeft(),
                    area.bottomRight(),
                    CommonOCRSettings.STARTUP_EXIT_HINT_SETTINGS,
                    false);
        } catch (OcrException | java.io.IOException | RuntimeException exception) {
            TaskControlSignals.rethrowControlSignal(exception);
            logDebug("Enlistment OCR unavailable: " + exception.getMessage());
            return "";
        }
    }

    private void warnWithCapture(String message, String situation) {
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "enlistment", situation,
                emuManager.peekLastFrame(EMULATOR_NUMBER), profile);
        logWarning(snapshot.isBlank() ? message : message + " " + snapshot);
    }

    private static String safe(String text) {
        return text == null ? "" : text.trim();
    }
}
