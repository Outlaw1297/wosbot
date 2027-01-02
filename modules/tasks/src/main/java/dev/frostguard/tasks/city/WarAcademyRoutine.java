package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.convert.RegexNumberParser;
import java.time.LocalDateTime;
import java.util.regex.Pattern;

public class WarAcademyRoutine extends DelayedTask {

private static final PointData REDEEM_TAB_BUTTON_VALUE = new PointData(642, 164);

private static final PointData SHARDS_OCR_TOP_LEFT_VALUE = new PointData(466, 456);

private static final PointData SHARDS_OCR_BOTTOM_RIGHT_VALUE = new PointData(624, 484);

private static final PointData REDEEM_BUTTON_VALUE = new PointData(545, 520);

private static final PointData MAX_SHARDS_BUTTON_LIMIT = new PointData(614, 705);

private static final PointData CONFIRM_BUTTON_VALUE = new PointData(358, 828);

private static final int RETRY_DELAY_MINUTES_MS = 5;

private static final OcrSettingsData SHARDS_OCR_SETTINGS_VALUE = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)

            .charWhitelist("0123456789")
            .build();

public WarAcademyRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    enum NavigationOutcome {
        REACHED,
        NOT_UNLOCKED,
        FAILED
    }

@Override
    protected void execute() {

        NavigationOutcome navigation = reachWarAcademy();
        if (navigation == NavigationOutcome.NOT_UNLOCKED) {
            LocalDateTime nextCheck = GameTimeUtils.dailyResetTime();
            logInfo(routineLogWarAcademyLine(
                    "War Academy is not unlocked on this account. Next check at " + nextCheck + "."));
            reschedule(nextCheck);
            return;
        }
        if (navigation != NavigationOutcome.REACHED) {
            logWarning(routineLogWarAcademyLine("Could not navigate to War Academy."));
            reschedule(LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS));
            return;
        }

        if (!openFireCrystalTechForRedeem()) {
            logWarning(routineLogWarAcademyLine("Could not open Fire Crystal Tech for Redeem."));
            reschedule(LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS));
            return;
        }

        if (!openUpRedeemSection()) {
            logWarning(routineLogWarAcademyLine("Could not open Redeem section."));
            reschedule(LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS));
            return;
        }

        Integer remainingShards = scanRemainingShards();

        if (remainingShards == null) {
            scheduleOcrRetry("initial shard count was unreadable", "initial-shards");
            return;
        }

        if (remainingShards <= 0) {
            logInfo(routineLogWarAcademyLine("Zero shards available to redeem."));
            reschedule(GameTimeUtils.dailyResetTime());
            return;
        }

        logInfo(routineLogWarAcademyLine(String.format("Detected %d shards to redeem.", remainingShards)));

        redeemMaximumShardsFlow();
        managePostRedemptionCheck(remainingShards);
    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

@Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

private void managePostRedemptionCheck(int initialShards) {
        logInfo(routineLogWarAcademyLine("Inspecting for additional shards after redemption."));

        Integer finalShards = scanRemainingShards();

        if (finalShards == null) {
            scheduleOcrRetry("final shard count was unreadable", "final-shards");
            return;
        }

        if (!redemptionMadeProgress(initialShards, finalShards)) {
            scheduleOcrRetry("shard count did not decrease after the redemption tap", "redemption-unconfirmed");
            return;
        }

        if (finalShards > 0) {
            logInfo(routineLogWarAcademyLine(String.format(
                    "Redeemed shards. %d remain and will wait until the next UTC day.", finalShards)));
        } else {
            logInfo(routineLogWarAcademyLine("Redeemed the available shards. Planning the next run for the next UTC day."));
        }
        reschedule(nextVisitAfterSuccessfulRedeem());
    }

private String routineLogWarAcademyLine(String note) {
        return "WarAcademyRoutine | " + note;
    }

private boolean redeemMaximumShardsFlow() {
        logInfo(routineLogWarAcademyLine("Redeeming maximum available shards."));


        logDebug(routineLogWarAcademyLine("Pressing Redeem button"));
        tapNear(REDEEM_BUTTON_VALUE);
        sleepTask(500);


        logDebug(routineLogWarAcademyLine("Selecting maximum shards"));
        tapNear(MAX_SHARDS_BUTTON_LIMIT);
        sleepTask(100);


        logDebug(routineLogWarAcademyLine("Confirming redemption"));
        tapNear(CONFIRM_BUTTON_VALUE);
        sleepTask(1000);


        logInfo(routineLogWarAcademyLine("Redemption controls were tapped; checking the resulting shard count."));
        return true;
    }

private void scheduleOcrRetry(String reason, String type) {
        LocalDateTime retryAt = LocalDateTime.now().plusMinutes(RETRY_DELAY_MINUTES_MS);
        String snapshot = TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "waracademy", type, profile);
        logWarning(routineLogWarAcademyLine(reason + "; retrying at "
                + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + "."));
        reschedule(retryAt);
    }

private Integer scanRemainingShards() {
        logInfo(routineLogWarAcademyLine("Reading remaining shards count via OCR."));

        Integer shards = integerHelper.attemptRecognition(
                SHARDS_OCR_TOP_LEFT_VALUE,
                SHARDS_OCR_BOTTOM_RIGHT_VALUE,
                5,
                200L,
                SHARDS_OCR_SETTINGS_VALUE,
                text -> RegexNumberParser.conformsTo(text, Pattern.compile(".*?(\\d+).*")),
                text -> RegexNumberParser.extractByPattern(text, Pattern.compile(".*?(\\d+).*")));

        if (shards != null) {
            logInfo(routineLogWarAcademyLine("Successfully read shards count: " + shards));
        } else {
            logWarning(routineLogWarAcademyLine("Could not read shards count via OCR."));
        }

        return shards;
    }

private boolean openUpRedeemSection() {
        logDebug(routineLogWarAcademyLine("Entering Redeem section"));

        tapNear(REDEEM_TAB_BUTTON_VALUE);
        sleepTask(500);


        return true;
    }

    NavigationOutcome reachWarAcademy() {
        logInfo(routineLogWarAcademyLine("Moving to War Academy."));
        return switch (navigationHelper.centerOnWarAcademy()) {
            case REACHED -> NavigationOutcome.REACHED;
            case NOT_UNLOCKED -> NavigationOutcome.NOT_UNLOCKED;
            case FAILED -> NavigationOutcome.FAILED;
        };
    }

    private boolean openFireCrystalTechForRedeem() {
        logDebug(routineLogWarAcademyLine("Entering Fire Crystal Tech to reach Redeem"));
        WarAcademyRadial.Menu radial = readRadial();
        if (!radial.visible() || radial.fireCrystal() == null) {
            logWarning(routineLogWarAcademyLine(
                    "War Academy radial was not readable; " + radial.evidence() + "."));
            return false;
        }
        tapNear(radial.fireCrystal());
        sleepTask(1500);
        ImageSearchResultData warAcademyUI = templateSearchHelper.locatePattern(
                TemplatesEnum.VALIDATION_WAR_ACADEMY_UI,
                SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!warAcademyUI.isFound()) {
            logWarning(routineLogWarAcademyLine("War Academy UI validation did not complete after Fire Crystal Tech."));
            return false;
        }
        return true;
    }

    private WarAcademyRadial.Menu readRadial() {
        WarAcademyRadial.Menu menu = WarAcademyRadial.Menu.missing("radial was not read");
        for (int attempt = 0; attempt < 3; attempt++) {
            if (attempt > 0) {
                sleepTask(500);
            }
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            menu = WarAcademyRadial.inspect(matcher(frame), ImageConverter.toBufferedImage(frame));
            if (menu.visible()) {
                return menu;
            }
        }
        return menu;
    }

    private FurnacePanelDetector.Matcher matcher(RawImageData frame) {
        return (template, area, threshold) -> emuManager.locatePattern(
                EMULATOR_NUMBER, frame, template, area.topLeft(), area.bottomRight(), threshold);
    }

static LocalDateTime nextVisitAfterSuccessfulRedeem() {
        return GameTimeUtils.dailyResetTime();
    }

static boolean redemptionMadeProgress(int initialShards, int finalShards) {
        return initialShards > 0 && finalShards < initialShards;
}
}
