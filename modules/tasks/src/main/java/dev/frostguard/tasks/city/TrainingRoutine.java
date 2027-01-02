package dev.frostguard.tasks.city;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.*;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.service.ConfigService;
import dev.frostguard.engine.service.TaskManagementService;
import dev.frostguard.tasks.diagnostics.TaskControlSignals;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;
import java.awt.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import static dev.frostguard.api.configs.ConfigurationKeyEnum.*;
import static dev.frostguard.api.configs.TemplatesEnum.*;
import static dev.frostguard.engine.nav.LeftMenuTextSettings.*;

public class TrainingRoutine extends DelayedTask {

private static final PointData TRAINING_CAMP_TAP_MIN_VALUE = new PointData(310, 650);

private static final PointData TRAINING_CAMP_TAP_MAX_VALUE = new PointData(450, 730);

// Camp taps sent before the camera arrived opened Chief Order or landed on empty ground.
private static final int CAMP_CAMERA_SETTLE_MS = 1200;

// The wider title box starting at x=140 read "Fiardy iInrantry" on a live Infantry camp.
private static final PointData CAMP_TITLE_TOP_LEFT = new PointData(180, 20);
private static final PointData CAMP_TITLE_BOTTOM_RIGHT = new PointData(540, 70);

private static final PointData MINISTRY_CONFIRM_MIN_VALUE = new PointData(440, 770);

private static final PointData MINISTRY_CONFIRM_MAX_VALUE = new PointData(580, 800);

private static final PointData MINISTRY_DETAILS_MIN_VALUE = new PointData(534, 692);

private static final PointData MINISTRY_DETAILS_MAX_VALUE = new PointData(633, 720);

private static final PointData MINISTRY_MORE_DETAILS_MIN_VALUE = new PointData(532, 1057);

private static final PointData MINISTRY_MORE_DETAILS_MAX_VALUE = new PointData(617, 1152);

private static final PointData TROOP_COUNT_INPUT_MIN_VALUE = new PointData(470, 1038);

private static final PointData TROOP_COUNT_INPUT_MAX_VALUE = new PointData(615, 1085);

private static final PointData TRAIN_TIME_TOP_LEFT_MS = new PointData(427, 1202);

private static final PointData TRAIN_TIME_BOTTOM_RIGHT_MS = new PointData(654, 1237);

private static final PointData MINISTRY_TIME_TOP_LEFT_MS = new PointData(397, 1069);

private static final PointData MINISTRY_TIME_BOTTOM_RIGHT_MS = new PointData(596, 1094);

private static final PointData POPUP_DISMISS_MIN_VALUE = new PointData(1, 0);

private static final PointData POPUP_DISMISS_MAX_VALUE = new PointData(720, 0);

private static final PointData TAB_SWIPE_RIGHT_START_VALUE = new PointData(610, 140);

private static final PointData TAB_SWIPE_RIGHT_END_VALUE = new PointData(130, 140);

private static final PointData TAB_SWIPE_LEFT_START_VALUE = new PointData(500, 128);

private static final PointData TAB_SWIPE_LEFT_END_VALUE = new PointData(630, 143);

private static final int TROOP_TIER_RESET_SETTLE_MS = 400;

private static final int MAX_TIER_RESET_RETRIES = 2;

private static final PointData PROMOTION_CONFIRM_POINT_VALUE = new PointData(523, 900);

private static final int MAX_QUEUE_STATUS_RETRIES_LIMIT = 3;

private static final int SOON_READY_THRESHOLD_MINUTES_VALUE = 3;

private static final int UPGRADING_RESCHEDULE_MINUTES_VALUE = 10;

private static final int TRAINING_BUTTON_RETRY_MINUTES_VALUE = 5;

private static final int MINISTRY_PROTECTION_WINDOW_MINUTES_VALUE = 30;

private static final int MAX_SUNFIRE_TAB_SWIPES_LIMIT = 3;

private static final int TAB_RESET_SWIPES_VALUE = 2;

private List<TroopTypeShape> enabledTroopTypes;

/** Set while any enabled, unreserved queue could not be read; caps the next run. */
private boolean unresolvedQueueRow;

private String unresolvedQueueSnapshot;

private boolean trainInfantry;

private boolean trainLancer;

private boolean trainMarksman;

private boolean prioritizePromotion;

private boolean ministryAppointmentEnabled;

private TroopTypeShape troopTypeBeingTrained;

private LocalDateTime appointmentTime;

public TrainingRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

protected void loadConfiguration() {
        this.trainInfantry = profile.getConfig(TRAIN_INFANTRY_BOOL, Boolean.class);
        this.trainLancer = profile.getConfig(TRAIN_LANCER_BOOL, Boolean.class);
        this.trainMarksman = profile.getConfig(TRAIN_MARKSMAN_BOOL, Boolean.class);
        this.prioritizePromotion = profile.getConfig(TRAIN_PRIORITIZE_PROMOTION_BOOL, Boolean.class);
        this.ministryAppointmentEnabled = profile.getConfig(TRAIN_MINISTRY_APPOINTMENT_BOOL, Boolean.class);

        Long appointmentTimestamp = profile.getConfig(TRAIN_MINISTRY_APPOINTMENT_TIME_LONG, Long.class);
        if (appointmentTimestamp != null && appointmentTimestamp > 0) {
            this.appointmentTime = LocalDateTime.ofInstant(
                    Instant.ofEpochMilli(appointmentTimestamp),
                    ZoneId.systemDefault());
        } else {
            this.appointmentTime = LocalDateTime.MIN;
        }

        logInfo(routineLogTrainingLine(String.format(
                "Configuration loaded - Infantry: %s, Lancer: %s, Marksman: %s, Promotion Priority: %s, Ministry: %s",
                trainInfantry, trainLancer, trainMarksman, prioritizePromotion, ministryAppointmentEnabled)));
    }

@Override
    protected void execute() {

        loadConfiguration();
        buildQueuesListFlow();

        if (enabledTroopTypes.isEmpty()) {
            manageNoQueuesSelected();
            return;
        }

        List<QueueSlot> analyzedQueues = inspectAllQueues();

        enabledTroopTypes.stream()
                .map(type -> Map.entry(type, reservationUntil(type)))
                .filter(entry -> entry.getValue().isPresent())
                .forEach(entry -> logInfo(routineLogTrainingLine(
                        "Skipping " + entry.getKey() + " training while reserved for construction; next check at "
                                + entry.getValue().orElseThrow().format(DATETIME_FORMATTER))));

        if (manageSoonReadyQueue(analyzedQueues))
            return;

        List<QueueSlot> readyQueues = filterReadyQueuesFlow(analyzedQueues);

        if (readyQueues.isEmpty()) {
            if (manageAllTrainingQueues(analyzedQueues))
                return;
            if (manageUpgradingQueues(analyzedQueues))
                return;
            manageNoReadyQueues();
            return;
        }

        refreshMinistryAppointmentIfNeeded();


        trainAllReadyQueuesFlow(readyQueues);

        logInfo(routineLogTrainingLine("Verifying final queue states via sidebar."));
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        List<QueueSlot> verifiedQueues = inspectAllQueues();
        deferToEarliestCompletion(extractExistingCompletionTimesFlow(verifiedQueues));
    }

@Override
    public boolean provideDailyMissionProgress() {
        return true;
    }

@Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

private enum TroopTypeShape {
        INFANTRY,
        LANCER,
        MARKSMAN
    }

private enum QueueMood {
        IDLE,
        TRAINING,
        COMPLETE,
        UPGRADING,
        UNKNOWN
    }

private record QueueSlot(TroopTypeShape type, QueueMood status, LocalDateTime readyAt) {
    }

private boolean shouldLimitTrainingForAppointmentFlow() {
        if (!ministryAppointmentEnabled || appointmentTime == null) {
            return false;
        }

        LocalDateTime now = LocalDateTime.now();
        LocalDateTime appointmentEnd = appointmentTime.plusMinutes(MINISTRY_PROTECTION_WINDOW_MINUTES_VALUE);

        if (now.isBefore(appointmentTime)) {
            Duration timeUntilAppointment = Duration.between(now, appointmentTime);
            logInfo(routineLogTrainingLine(String.format("BEFORE appointment window. Time until appointment: %02d:%02d:%02d",
                    timeUntilAppointment.toHours(),
                    timeUntilAppointment.toMinutesPart(),
                    timeUntilAppointment.toSecondsPart())));
            return true;
        } else if (now.isAfter(appointmentTime) && now.isBefore(appointmentEnd)) {
            long minutesIntoAppointment = Duration.between(appointmentTime, now).toMinutes();
            logInfo(routineLogTrainingLine(String.format("INSIDE appointment window (%d/%d minutes). Training maximum.",
                    minutesIntoAppointment, MINISTRY_PROTECTION_WINDOW_MINUTES_VALUE)));
            return false;
        } else {
            logInfo(routineLogTrainingLine("AFTER appointment window. Training maximum."));
            return false;
        }
    }

private boolean performLimitedTrainingForAppointment(QueueSlot queue) {
        LocalDateTime now = LocalDateTime.now();


        Duration neededTime = Duration.between(now, appointmentTime);

        logInfo(routineLogTrainingLine(String.format("Calculating limited training. Time until appointment: %02d:%02d:%02d",
                neededTime.toHours(),
                neededTime.toMinutesPart(),
                neededTime.toSecondsPart())));


        if (selectHighestUnlockedTroopLevel(troopTypeBeingTrained) == -1) {
            logWarning(routineLogTrainingLine("No unlocked troop level confirmed. Skipping limited training."));
            return false;
        }

        emuManager.captureScreen(EMULATOR_NUMBER);

        Duration trainTime = extractMaxTrainingTimeFlow();
        Integer maxTroops = extractMaxTroopCountFlow();

        if (trainTime == null || maxTroops == null) {
            logWarning(routineLogTrainingLine("Could not read training data. Training maximum as fallback."));


            pressTrainButton();
            return true;
        }

        if (maxTroops == 0) {
            logWarning(routineLogTrainingLine("Max troops is zero. Zero training possible."));
            return false;
        }

        trainOptimalTroopCountFlow(trainTime, maxTroops, neededTime);
        return true;
    }

private void refreshMinistryAppointmentIfNeeded() {
        if (!ministryAppointmentEnabled || appointmentTime == null) {
            return;
        }

        LocalDateTime now = LocalDateTime.now();
        long minutesSinceAppointment = ChronoUnit.MINUTES.between(appointmentTime, now);

        if (minutesSinceAppointment < MINISTRY_PROTECTION_WINDOW_MINUTES_VALUE) {
            logInfo(routineLogTrainingLine(String.format("Ministry appointment protected. %d minutes remaining.",
                    MINISTRY_PROTECTION_WINDOW_MINUTES_VALUE - minutesSinceAppointment)));
            return;
        }

        logInfo(routineLogTrainingLine("Ministry appointment protection expired. Inspecting for reappointment."));

        if (!reachSunfireCastleTab()) {
            logWarning(routineLogTrainingLine("Could not navigate to Sunfire Castle. Skipping ministry appointment update."));
            return;
        }

        applyForMinistryAppointmentFlow();
        scanAndUpdateAppointmentTime();

        persistAppointmentTimeFlow();


        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
    }

private List<LocalDateTime> extractExistingCompletionTimesFlow(List<QueueSlot> queues) {
        return queues.stream()
                .filter(q -> q.status() == QueueMood.TRAINING)
                .filter(q -> !isReservedForConstruction(q.type()))
                .map(QueueSlot::readyAt)
                .filter(Objects::nonNull)
                .toList();
    }

private boolean performPromotionPriorityTraining(QueueSlot queue) {
        logInfo(routineLogTrainingLine("Executing promotion-priority training for " + queue.type().name()));

        int maxLevel = selectHighestUnlockedTroopLevel(queue.type());

        if (maxLevel == -1) {
            logWarning(routineLogTrainingLine("No unlocked troop level confirmed. Skipping training."));
            return false;
        }

        logInfo(routineLogTrainingLine("Maximum unlocked troop level: " + maxLevel));
        resetTroopListToStartFlow();

        boolean promotionExecuted = attemptTroopPromotionsFlow(queue.type(), maxLevel);

        if (promotionExecuted) {
            logInfo(routineLogTrainingLine("Promotion executed finished cleanly."));
            return true;
        } else {
            logInfo(routineLogTrainingLine("Zero promotable troops detected. Reselecting highest unlocked level for normal training."));
            int selectedLevel = selectHighestUnlockedTroopLevel(queue.type(), maxLevel);
            if (selectedLevel < maxLevel) {
                logWarning(routineLogTrainingLine("Could not reselect T" + maxLevel + " (selected " + selectedLevel
                        + "). Skipping normal training."));
                return false;
            }
            logInfo(routineLogTrainingLine("Reselected level " + selectedLevel + " for normal training."));
            pressTrainButton();
            return true;
        }
    }

private int extractLevelFromTemplateNameFlow(String templateName) {
        try {
            String levelStr = templateName.replaceAll("[^0-9]", "");

            if (levelStr.isEmpty()) {
                return -1;
            }

            return Integer.parseInt(levelStr);
        } catch (NumberFormatException e) {
            logError(routineLogTrainingLine("Could not extract level from: " + templateName), e);
            return -1;
        }
    }

private TrainingTierBarReader.Card revealPromotionTier(int tier, List<TemplatesEnum> templates) {
        return TrainingPromotionScan.reveal(new TrainingPromotionScan.TierBar() {
            @Override
            public TrainingTierBarReader.Reading read() {
                return readTroopTierBar(templates);
            }

            @Override
            public void stepTowardHigherTiers() {
                swipe(TrainingTroopTierBar.pageTowardHigherFrom(), TrainingTroopTierBar.pageTowardHigherTo(),
                        TrainingTroopTierBar.PAGE_STEP_DURATION_MS);
                sleepTask(TROOP_TIER_RESET_SETTLE_MS);
            }

            @Override
            public void resetToLowerEnd() {
                resetTroopListToStartFlow();
            }
        }, tier);
    }

private boolean attemptSingleTroopPromotionFlow(TrainingTierBarReader.Card card) {
        TemplatesEnum template = card.template();
        logDebug(routineLogTrainingLine("Attempting promotion for: " + template.name()));

        tapInside(card.match());
        sleepTask(300);

        emuManager.captureScreen(EMULATOR_NUMBER);
        ImageSearchResultData promoteButton = templateSearchHelper.locatePattern(
                TRAINING_TROOP_PROMOTE,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (promoteButton.isFound()) {
            return performPromotion(template, promoteButton);
        }
        logDebug(routineLogTrainingLine("Promotion not available for: " + template.name()));
        return false;
    }

private void applyForMinistryAppointmentFlow() {
        tapInside(MINISTRY_DETAILS_MIN_VALUE, MINISTRY_DETAILS_MAX_VALUE, 1, 300);
        tapInside(MINISTRY_MORE_DETAILS_MIN_VALUE, MINISTRY_MORE_DETAILS_MAX_VALUE, 1, 300);

        ImageSearchResultData applyButton = templateSearchHelper.locatePattern(
                SUNFIRE_MINISTRY_APPLY_BUTTON,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (applyButton.isFound()) {
            logInfo(routineLogTrainingLine("Applying for ministry appointment"));
            tapInside(applyButton.getPoint(), applyButton.getPoint(), 1, 1000);
            tapInside(MINISTRY_CONFIRM_MIN_VALUE, MINISTRY_CONFIRM_MAX_VALUE, 1, 2500);
        } else {
            logInfo(routineLogTrainingLine("Apply button not detected. May already have active appointment."));
        }
    }

private String normalizeMinistryTimeTextFlow(String text) {
        if (text == null) {
            return "";
        }
        String normalized = text.trim().toLowerCase().replace(" ", "");
        if (normalized.startsWith(":")) {
            normalized = normalized.substring(1);
        }
        return normalized.replace("d:", "d");
    }

private void scanAndUpdateAppointmentTime() {
        Duration activeAppointmentTime = durationHelper.attemptRecognition(
                MINISTRY_TIME_TOP_LEFT_MS,
                MINISTRY_TIME_BOTTOM_RIGHT_MS,
                5,
                200L,
                OcrSettingsData.assembler()
                        .stripBackground(true)
                        .setTextColor(new Color(121, 136, 155))
                        .charWhitelist("0123456789:d")
                        .build(),
                text -> GameTimeUtils.isAcceptedFormat(normalizeMinistryTimeTextFlow(text)),
                text -> GameTimeUtils.parseDuration(normalizeMinistryTimeTextFlow(text)));

        if (activeAppointmentTime != null) {
            appointmentTime = LocalDateTime.now().plusSeconds(activeAppointmentTime.getSeconds());
            logInfo(routineLogTrainingLine("Ministry appointment time: " + appointmentTime.format(DATETIME_FORMATTER)));
        } else {
            logInfo(routineLogTrainingLine("Could not read appointment time. Applying to now for normal training."));
            appointmentTime = LocalDateTime.now();
        }
    }

private void manageTrainingButtonNotFound(QueueSlot queue) {
        logWarning(routineLogTrainingLine("Training button not detected for " + queue.type().name() +
                ". Will retry in " + TRAINING_BUTTON_RETRY_MINUTES_VALUE + " minutes."));
    }

private void trainOptimalTroopCountFlow(Duration trainTime, int maxTroops, Duration neededTime) {
        String trainTimeStr = formatDurationFlow(trainTime);
        String neededTimeStr = formatDurationFlow(neededTime);

        logInfo(routineLogTrainingLine(String.format("Max troops: %d | Train time for max: %s | Time available: %s",
                maxTroops, trainTimeStr, neededTimeStr)));

        if (trainTime.compareTo(neededTime) <= 0) {
            trainMaximumTroopsFlow(trainTimeStr, neededTimeStr, maxTroops);
        } else {
            trainCalculatedTroopsFlow(trainTime, maxTroops, neededTime, trainTimeStr, neededTimeStr);
        }
    }

private boolean seekSunfireCastleWithSwipe() {
        logInfo(routineLogTrainingLine("Sunfire Castle not immediately visible. Swiping to locate."));

        resetTabPositionFlow();

        for (int attempt = 0; attempt < MAX_SUNFIRE_TAB_SWIPES_LIMIT; attempt++) {
            ImageSearchResultData sunfireCastle = templateSearchHelper.locatePattern(
                    EVENTS_SUNFIRE_TAB,
                    SearchConfigConstants.DEFAULT_SINGLE);

            if (sunfireCastle.isFound()) {
                tapInside(sunfireCastle.getPoint(), sunfireCastle.getPoint(), 1, 500);
                return true;
            }

            logDebug(routineLogTrainingLine("Sunfire Castle not detected. Swiping left (attempt " +
                    (attempt + 1) + "/" + MAX_SUNFIRE_TAB_SWIPES_LIMIT + ")"));

            swipe(TAB_SWIPE_LEFT_START_VALUE, TAB_SWIPE_LEFT_END_VALUE);
            sleepTask(300);

        }

        logWarning(routineLogTrainingLine("Sunfire Castle tab not detected after all swipe attempts"));
        return false;
    }

private List<Integer> retryUnknownQueuesOnceFlow(
            List<QueueSlot> results,
            List<Integer> unknownIndices) {

        List<Integer> stillUnknown = new ArrayList<>();

        for (int queueIndex : unknownIndices) {
            TroopTypeShape troopType = enabledTroopTypes.get(queueIndex);

            logDebug(routineLogTrainingLine("Retrying queue: " + troopType.name()));

            // The row may be scrolled out of view; scan the sidebar for its icon first.
            if (!scanSidebarForRow(troopType).isFound()) {
                logInfo(routineLogTrainingLine(troopType.name() + " row icon not found after a sidebar scan"));
                stillUnknown.add(queueIndex);
                continue;
            }
            emuManager.captureScreen(EMULATOR_NUMBER);
            QueueSlot newInfo = inspectQueueState(troopType);

            if (newInfo.status() != QueueMood.UNKNOWN) {
                logInfo(routineLogTrainingLine("Queue " + troopType.name() + " resolved to: " + newInfo.status()));
                results.set(queueIndex, newInfo);
            } else {
                stillUnknown.add(queueIndex);
            }
        }

        return stillUnknown;
    }

private void persistAppointmentTimeFlow() {
        long timestamp = appointmentTime.atZone(ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();

        ConfigService.obtain().writeAccountSetting(
                profile,
                TRAIN_MINISTRY_APPOINTMENT_TIME_LONG,
                String.valueOf(timestamp));
    }

private Duration extractMaxTrainingTimeFlow() {
        return durationHelper.attemptRecognition(
                TRAIN_TIME_TOP_LEFT_MS,
                TRAIN_TIME_BOTTOM_RIGHT_MS,
                3,
                200L,
                OcrSettingsData.assembler()
                        .charWhitelist("0123456789")
                        .stripBackground(true)
                        .setTextColor(new Color(254, 254, 254))
                        .build(),
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);
    }

private boolean attemptTroopPromotionsFlow(TroopTypeShape troopType, int maxLevel) {
        List<TemplatesEnum> templates = resolveTroopsTemplates(troopType);
        logInfo(routineLogTrainingLine("Scanning for promotable troops (levels < " + maxLevel + ")"));

        for (int i = templates.size() - 1; i >= 0; i--) {
            TemplatesEnum template = templates.get(i);
            int templateLevel = extractLevelFromTemplateNameFlow(template.name());

            if (templateLevel > 0 && templateLevel < maxLevel) {
                TrainingTierBarReader.Card card = revealPromotionTier(templateLevel, templates);
                if (card == null && !campTitleMatches(troopType)) {
                    logInfo(routineLogTrainingLine("The camp closed while looking for " + template.name()
                            + "; reopening it."));
                    if (!reopenTrainingCamp(troopType)) {
                        logInfo(routineLogTrainingLine("Could not reopen the " + troopType.name()
                                + " camp; ending the promotion scan."));
                        return false;
                    }
                    card = revealPromotionTier(templateLevel, templates);
                }
                if (card == null) {
                    logInfo(routineLogTrainingLine("Could not bring " + template.name()
                            + " into view; skipping that tier."));
                    continue;
                }
                if (attemptSingleTroopPromotionFlow(card)) {
                    return true;
                }
            }
        }

        logInfo(routineLogTrainingLine("Zero promotable troops detected."));
        return false;
    }

private void trainCalculatedTroopsFlow(
            Duration trainTime,
            int maxTroops,
            Duration neededTime,
            String trainTimeStr,
            String neededTimeStr) {

        long secondsPerTroop = trainTime.getSeconds() / maxTroops;
        int troopsToTrain = (int) (neededTime.getSeconds() / secondsPerTroop);

        if (troopsToTrain > maxTroops) {
            troopsToTrain = maxTroops;
        }

        if (troopsToTrain <= 0) {
            logWarning(routineLogTrainingLine("Calculated troops is zero or negative. Skipping training."));
            return;
        }

        Duration calculatedTrainTime = Duration.ofSeconds(secondsPerTroop * troopsToTrain);
        String calculatedTimeStr = formatDurationFlow(calculatedTrainTime);

        logInfo(routineLogTrainingLine(String.format("Train time (%s) exceeds available time (%s).",
                trainTimeStr, neededTimeStr)));
        logInfo(routineLogTrainingLine(String.format("Calculated: %d troops (%.1f sec/troop) = ~%s training time",
                troopsToTrain, (double) secondsPerTroop, calculatedTimeStr)));

        inputTroopCountFlow(troopsToTrain);
        pressTrainButton();
    }

private void resetTroopListToStartFlow() {
        logInfo(routineLogTrainingLine("Resetting the troop tier bar to the lower-tier end."));
        swipeTroopTierBar(
                TrainingTroopTierBar.towardLowerFrom(),
                TrainingTroopTierBar.towardLowerTo());
    }

private List<Integer> locateUnknownQueueIndices(List<QueueSlot> results) {
        List<Integer> indices = new ArrayList<>();
        for (int i = 0; i < results.size(); i++) {
            if (results.get(i).status() == QueueMood.UNKNOWN) {
                indices.add(i);
            }
        }
        return indices;
    }

private void deferToEarliestCompletion(List<LocalDateTime> completionTimes) {
        List<LocalDateTime> candidates = new ArrayList<>(completionTimes);
        earliestReservationCheck().ifPresent(candidates::add);

        if (candidates.isEmpty()) {
            logInfo(routineLogTrainingLine("Zero completion times extracted. Planning next run retry soon."));
            scheduleNextRun(LocalDateTime.now().plusMinutes(TRAINING_BUTTON_RETRY_MINUTES_VALUE));
            return;
        }

        LocalDateTime earliest = candidates.stream()
                .filter(Objects::nonNull)
                .min(LocalDateTime::compareTo)
                .orElse(LocalDateTime.now().plusMinutes(TRAINING_BUTTON_RETRY_MINUTES_VALUE));


        if (ministryAppointmentEnabled && appointmentTime != null) {
            if (earliest.isBefore(appointmentTime)) {
                long minutesUntilAppointment = ChronoUnit.MINUTES.between(earliest, appointmentTime);


                if (minutesUntilAppointment <= SOON_READY_THRESHOLD_MINUTES_VALUE) {
                    logInfo(routineLogTrainingLine(String.format(
                            "Training completes %d min before appointment. Waiting for appointment at %s to maximize bonus.",
                            minutesUntilAppointment,
                            appointmentTime.format(DATETIME_FORMATTER))));
                    scheduleNextRun(appointmentTime);
                    return;
                }


                logInfo(routineLogTrainingLine(String.format(
                        "Training completes at %s (%d min before appointment at %s). Will train more limited troops.",
                        earliest.format(DATETIME_FORMATTER),
                        minutesUntilAppointment,
                        appointmentTime.format(DATETIME_FORMATTER))));
            }
        }

        logInfo(routineLogTrainingLine("Planning next run to earliest completion: " + earliest.format(DATETIME_FORMATTER)));
        scheduleNextRun(earliest);
    }

private Integer extractMaxTroopCountFlow() {
        return integerHelper.attemptRecognition(
                TROOP_COUNT_INPUT_MIN_VALUE,
                TROOP_COUNT_INPUT_MAX_VALUE,
                5,
                200L,
                OcrSettingsData.assembler()
                        .charWhitelist("0123456789")
                        .stripBackground(true)
                        .setTextColor(new Color(254, 254, 254))
                        .build(),
                text -> RegexNumberParser.conformsTo(text, Pattern.compile(".*?(\\d+).*")),
                text -> RegexNumberParser.extractByPattern(text, Pattern.compile(".*?(\\d+).*")));
    }

    private void trainAllReadyQueuesFlow(List<QueueSlot> readyQueues) {

        boolean inTrainingInterface = false;

        for (QueueSlot queue : readyQueues) {
            troopTypeBeingTrained = queue.type();
            boolean trainingStartedSuccessfully = false;

            if (!inTrainingInterface) {
                navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
                marchHelper.openLeftMenuCitySection(true);
                AreaData areaToTap = TrainingSidebarRow.textArea(scanSidebarForRow(queue.type()));
                if (areaToTap != null) {
                    openCampFromRow(areaToTap);
                    if (openUpTrainingInterface()) {
                        inTrainingInterface = true;
                    }
                }
            } else {
                logInfo(routineLogTrainingLine("Switching to tab: " + queue.type().name()));
                if (!ensureCampTab(queue.type())) {
                    String snapshot = TaskDiagnosticSnapshots.capture(
                            emuManager, EMULATOR_NUMBER, "training", "camp-tab-unchanged", profile);
                    logWarning(routineLogTrainingLine("Expected the " + queue.type().name()
                            + " camp title after the tab tap; the title did not change. Falling back to a single-camp visit. "
                            + snapshot));
                    inTrainingInterface = false;
                }
            }

            if (inTrainingInterface) {
                trainingStartedSuccessfully = performTrainingForQueue(queue);
            }

            if (!trainingStartedSuccessfully) {
                // The single queue flow warns itself when it cannot start training either.
                logInfo(routineLogTrainingLine("Multi-tab flow failed for " + queue.type().name() + ". Falling back to single queue flow."));
                
                // Reset state by forcing a menu close (which acts as a generic back/reset in many cases)
                marchHelper.closeLeftMenu();
                for (int i = 0; i < 3; i++) {
                    dismissPopupsFlow();
                }
                
                inTrainingInterface = false;

                trainSingleQueueFlow(queue);
            }
        }
    }

    private boolean ensureCampTab(TroopTypeShape type) {
        for (int attempt = 1; attempt <= 3; attempt++) {
            switchTrainingTab(type);
            sleepTask(attempt == 1 ? 500 : 800);
            if (campTitleMatches(type)) {
                return true;
            }
            if (attempt < 3) {
                logInfo(routineLogTrainingLine("Camp tab did not change; tapping " + type.name()
                        + " again (" + attempt + "/3)."));
            }
        }
        return false;
    }

    private boolean campTitleMatches(TroopTypeShape type) {
        return campTitleIndicates(type.name(), readCampTitle());
    }

    static boolean campTitleIndicates(String troopTypeName, String title) {
        if (troopTypeName == null || title == null || title.isBlank()) {
            return false;
        }
        return title.toLowerCase(Locale.ROOT).contains(troopTypeName.toLowerCase(Locale.ROOT));
    }

    private void switchTrainingTab(TroopTypeShape type) {
        switch (type) {
            case INFANTRY -> tapNear(new dev.frostguard.api.domain.PointData(120, 1213));
            case LANCER -> tapNear(new dev.frostguard.api.domain.PointData(360, 1213));
            case MARKSMAN -> tapNear(new dev.frostguard.api.domain.PointData(600, 1213));
        }
    }

    private boolean performTrainingForQueue(QueueSlot queue) {
        if (shouldLimitTrainingForAppointmentFlow()) {
            return performLimitedTrainingForAppointment(queue);
        } else {
            return performMaximumTraining(queue);
        }
    }

private void resetTroopListToEndFlow() {
        logInfo(routineLogTrainingLine("Resetting the troop tier bar to the higher-tier end."));
        // Reverse of the lower-tier reset: finger travels right→left so higher cards enter the viewport.
        // Long travel must use the same 800ms drag as the lower-tier reset; default ADB duration left
        // the bar on T5 after a confirmed T9/T10 max (live Dec 6 account logs).
        swipeTroopTierBar(
                TrainingTroopTierBar.towardHigherFrom(),
                TrainingTroopTierBar.towardHigherTo());
    }

private void swipeTroopTierBar(PointData from, PointData to) {
        for (int i = 0; i < TrainingTroopTierBar.RESET_SWIPES; i++) {
            swipe(from, to, TrainingTroopTierBar.RESET_DURATION_MS);
        }
        sleepTask(TROOP_TIER_RESET_SETTLE_MS);
    }

private boolean openUpTrainingInterface() {
        ImageSearchResultData trainingButton = templateSearchHelper.locatePattern(
                BUILDING_BUTTON_TRAIN,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (!trainingButton.isFound()) {
            return false;
        }

        tapInside(trainingButton.getPoint(), trainingButton.getPoint(), 1, 1000);
        sleepTask(500);
        return campTitleOpen();
    }

    private boolean campTitleOpen() {
        String title = readCampTitle();
        return campTitleIndicates("INFANTRY", title)
                || campTitleIndicates("LANCER", title)
                || campTitleIndicates("MARKSMAN", title);
    }

    private String readCampTitle() {
        return stringHelper.attemptRecognition(
                CAMP_TITLE_TOP_LEFT, CAMP_TITLE_BOTTOM_RIGHT, 1, 0L,
                dev.frostguard.engine.nav.CommonOCRSettings.SURVIVOR_STATUS_BUILDING_NAME_SETTINGS,
                text -> text != null, text -> text);
    }

private boolean manageAllTrainingQueues(List<QueueSlot> queues) {
        boolean allTraining = queues.stream()
                .allMatch(q -> q.status() == QueueMood.TRAINING || isReservedForConstruction(q.type()));

        if (!allTraining) {
            return false;
        }

        Optional<LocalDateTime> nextReadyTime = queues.stream()
                .filter(q -> !isReservedForConstruction(q.type()))
                .map(QueueSlot::readyAt)
                .filter(Objects::nonNull)
                .min(LocalDateTime::compareTo);

        Optional<LocalDateTime> reservationRelease = earliestReservationCheck();
        if (reservationRelease.isPresent()
                && (nextReadyTime.isEmpty() || reservationRelease.get().isBefore(nextReadyTime.get()))) {
            nextReadyTime = reservationRelease;
        }

        if (nextReadyTime.isPresent()) {
            logInfo(routineLogTrainingLine("All queues TRAINING. Planning next run to earliest completion: " +
                    nextReadyTime.get().format(DATETIME_FORMATTER)));

            scheduleNextRun(nextReadyTime.get());
            marchHelper.closeLeftMenu();
            return true;
        } else {
            logWarning(routineLogTrainingLine("All queues TRAINING but couldn't determine next ready time. Continuing."));
            return false;
        }
    }

private void logUnresolvedQueuesFlow(List<Integer> unknownIndices) {
        if (!unknownIndices.isEmpty()) {
            unresolvedQueueRow = true;
            if (unresolvedQueueSnapshot == null) {
                // The sidebar is still open here, so the frame shows the rows that could not be read.
                unresolvedQueueSnapshot = TaskDiagnosticSnapshots.capture(
                        emuManager, EMULATOR_NUMBER, "training", "queue-row-unknown", profile);
            }
            List<String> unknownNames = unknownIndices.stream()
                    .map(index -> enabledTroopTypes.get(index).name())
                    .toList();
            logWarning(routineLogTrainingLine("After " + MAX_QUEUE_STATUS_RETRIES_LIMIT
                    + " retries, queue state is still unknown for " + unknownNames
                    + "; " + unresolvedQueueSnapshot));
        } else {
            logInfo(routineLogTrainingLine("All queues finished cleanly identified after retries."));
        }
    }

private QueueSlot inspectForStateKeywords(
            AreaData queueArea,
            TroopTypeShape troopType,
            OcrSettingsData[] settingsToTry) {

        ResilientOcrExecutor<String> frameReader =
                new ResilientOcrExecutor<>(provider.reusingLastFrame());
        for (OcrSettingsData ocrPreset : settingsToTry) {
            try {
                String text = frameReader.attemptRecognition(
                        queueArea.topLeft(),
                        queueArea.bottomRight(),
                        1,
                        300L,
                        ocrPreset,
                        s -> !s.isEmpty(),
                        s -> s);

                if (text != null && !text.trim().isEmpty()) {
                    String lowerText = text.trim().toLowerCase();

                    if (lowerText.contains("idle")) {
                        logInfo(routineLogTrainingLine(troopType + " queue is IDLE"));
                        return new QueueSlot(troopType, QueueMood.IDLE, null);
                    }

                    if (lowerText.contains("upgrading") || lowerText.contains("upgrade")
                            || lowerText.contains("upgrad") || lowerText.contains("gradin")) {
                        LocalDateTime cooldownUntil = recordBuildingUpgradingCooldown(troopType);
                        logInfo(routineLogTrainingLine(troopType + " queue is UPGRADING; skipping until "
                                + cooldownUntil.format(DATETIME_FORMATTER)));
                        return new QueueSlot(troopType, QueueMood.UPGRADING, null);
                    }

                    if (lowerText.contains("complete")) {
                        logInfo(routineLogTrainingLine(troopType + " queue is COMPLETE"));
                        return new QueueSlot(troopType, QueueMood.COMPLETE, null);
                    }
                }
            } catch (Exception e) {
                logWarning(routineLogTrainingLine("Error extracting queue state text: " + e.getMessage()));
            }
        }

        return null;
    }

private int selectHighestUnlockedTroopLevel(TroopTypeShape troopType) {
        return selectHighestUnlockedTroopLevel(troopType, 1);
    }

private int selectHighestUnlockedTroopLevel(TroopTypeShape troopType, int knownUnlockedLevel) {
        List<TemplatesEnum> templates = resolveTroopsTemplates(troopType);
        resetTroopListToEndFlow();
        TrainingTierBarReader.Reading endPage = readTroopTierBar(templates);
        for (int retry = 1; retry <= MAX_TIER_RESET_RETRIES && !reachesKnownTier(endPage, knownUnlockedLevel); retry++) {
            logInfo(routineLogTrainingLine("Troop tier bar did not reach T" + knownUnlockedLevel
                    + " (" + endPage.describe() + "); resetting again."));
            resetTroopListToEndFlow();
            endPage = readTroopTierBar(templates);
        }
        if (!reachesKnownTier(endPage, knownUnlockedLevel)) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "training", "tier-reset-short", profile);
            logWarning(routineLogTrainingLine(troopType + " tier bar stayed below T" + knownUnlockedLevel
                    + " (" + endPage.describe() + "); " + snapshot + "."));
            return -1;
        }
        TrainingTierBarReader.Reading[] pending = {endPage};
        TrainingTierSelector.Selection selection = TrainingTierSelector.findHighestUnlocked(
                new TrainingTierSelector.TierBar() {
                    @Override
                    public TrainingTierBarReader.Reading read() {
                        TrainingTierBarReader.Reading reading = pending[0];
                        pending[0] = null;
                        return reading != null ? reading : readTroopTierBar(templates);
                    }

                    @Override
                    public TrainingTierSelector.TierState probe(TrainingTierBarReader.Card card) {
                        return probeTroopTier(card);
                    }

                    @Override
                    public void stepTowardLowerTiers() {
                        swipe(
                                TrainingTroopTierBar.pageTowardLowerFrom(),
                                TrainingTroopTierBar.pageTowardLowerTo(),
                                TrainingTroopTierBar.PAGE_STEP_DURATION_MS);
                        sleepTask(TROOP_TIER_RESET_SETTLE_MS);
                    }
                });
        reportUnidentifiedHigherTier(troopType, selection.firstPage());

        if (selection.outcome() == TrainingTierSelector.Outcome.SELECTED) {
            int level = selection.tier().getAsInt();
            logInfo(routineLogTrainingLine("Selected highest unlocked troop level: " + level
                    + " for " + troopType + " (higher-end page: " + selection.firstPage().describe() + ")"));
            return level;
        }

        String detail = selection.failedPage() == null ? "" : " Page: " + selection.failedPage().describe() + ".";
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "training",
                "tier-" + selection.outcome().name().toLowerCase(Locale.ROOT).replace('_', '-'), profile);
        logWarning(routineLogTrainingLine("Could not select an unlocked troop level for " + troopType
                + ": " + selection.outcome() + "." + detail + " Snapshot: " + snapshot));
        return -1;
    }

    /** A reset that leaves the bar below an already confirmed tier would train a lower tier. */
    static boolean reachesKnownTier(TrainingTierBarReader.Reading page, int knownUnlockedLevel) {
        return page.isEmpty() || page.highestTier() >= knownUnlockedLevel;
    }

private TrainingTierBarReader.Reading readTroopTierBar(List<TemplatesEnum> templates) {
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        return TrainingTierBarReader.read(
                templates,
                template -> emuManager.locatePattern(
                        EMULATOR_NUMBER,
                        frame,
                        template,
                        TrainingTierBarReader.BAR_TOP_LEFT,
                        TrainingTierBarReader.BAR_BOTTOM_RIGHT,
                        0),
                (template, topLeft, bottomRight) -> emuManager.locatePatternMono(
                        EMULATOR_NUMBER, frame, template, topLeft, bottomRight, 0));
    }

private void reportUnidentifiedHigherTier(TroopTypeShape troopType, TrainingTierBarReader.Reading firstPage) {
        if (firstPage == null || firstPage.isEmpty() || firstPage.unidentifiedHigherSlots() == 0) {
            return;
        }
        // At the higher-tier end the rightmost card is the top tier. A card right of the highest identified
        // tier is a template miss or a tier newer than the templates; it is never trained unidentified.
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "training", "tier-unidentified-higher", profile);
        logWarning(routineLogTrainingLine(troopType + " shows " + firstPage.unidentifiedHigherSlots()
                + " card(s) above identified T" + firstPage.highestTier()
                + " with no matching tier template. Snapshot: " + snapshot));
    }

private TrainingTierSelector.TierState probeTroopTier(TrainingTierBarReader.Card card) {
        // Locked greyscale cards still identify as their tier, so identity alone cannot prove that a tier is
        // trainable. Select the card and confirm its lock state separately.
        tapInside(card.match());
        if (troopLockVisible()) {
            logInfo(routineLogTrainingLine("Troop level locked: " + card.template().name() + ". Continuing search."));
            return TrainingTierSelector.TierState.LOCKED;
        }
        // A short probe treated a locked T10 card as unlocked; the later reselect
        // then saw the lock. Recheck once before accepting the tier.
        sleepTask(400);
        if (troopLockVisible()) {
            logInfo(routineLogTrainingLine("Troop level locked: " + card.template().name() + ". Continuing search."));
            return TrainingTierSelector.TierState.LOCKED;
        }

        return TrainingTierSelector.TierState.UNLOCKED;
    }

    private boolean troopLockVisible() {
        sleepTask(500);
        emuManager.captureScreen(EMULATOR_NUMBER);
        return templateSearchHelper.locatePattern(
                TRAINING_TROOP_LOCKED,
                SearchConfigConstants.DEFAULT_SINGLE).isFound();
    }

private void trainMaximumTroopsFlow(String trainTimeStr, String neededTimeStr, int maxTroops) {
        logInfo(routineLogTrainingLine(String.format("Train time (%s) fits within available time (%s). Training MAX: %d",
                trainTimeStr, neededTimeStr, maxTroops)));

        pressTrainButton();
    }

private String routineLogTrainingLine(String note) {
        return "TrainingRoutine | " + note;
    }

private List<QueueSlot> retryUnknownQueuesFlow(List<QueueSlot> initialResults) {
        List<Integer> unknownIndices = locateUnknownQueueIndices(initialResults);

        if (unknownIndices.isEmpty()) {
            return initialResults;
        }

        logInfo(routineLogTrainingLine("Detected " + unknownIndices.size() + " queues with UNKNOWN status. Performing retries."));

        for (int attempt = 1; attempt <= MAX_QUEUE_STATUS_RETRIES_LIMIT; attempt++) {
            if (unknownIndices.isEmpty())
                break;

            logInfo(routineLogTrainingLine("Retry attempt " + attempt + "/" + MAX_QUEUE_STATUS_RETRIES_LIMIT));

            marchHelper.openLeftMenuCitySection(true);
            emuManager.captureScreen(EMULATOR_NUMBER);

            unknownIndices = retryUnknownQueuesOnceFlow(initialResults, unknownIndices);
        }

        logUnresolvedQueuesFlow(unknownIndices);
        return initialResults;
    }

private List<TemplatesEnum> resolveTroopsTemplates(TroopTypeShape type) {
        List<TemplatesEnum> templates = new ArrayList<>();

        return switch (type) {
            case INFANTRY -> {
                templates.add(TRAINING_INFANTRY_T12);
                templates.add(TRAINING_INFANTRY_T11);
                templates.add(TRAINING_INFANTRY_T10);
                templates.add(TRAINING_INFANTRY_T9);
                templates.add(TRAINING_INFANTRY_T8);
                templates.add(TRAINING_INFANTRY_T7);
                templates.add(TRAINING_INFANTRY_T6);
                templates.add(TRAINING_INFANTRY_T5);
                templates.add(TRAINING_INFANTRY_T4);
                templates.add(TRAINING_INFANTRY_T3);
                templates.add(TRAINING_INFANTRY_T2);
                templates.add(TRAINING_INFANTRY_T1);
                yield templates;
            }
            case LANCER -> {
                templates.add(TRAINING_LANCER_T12);
                templates.add(TRAINING_LANCER_T11);
                templates.add(TRAINING_LANCER_T10);
                templates.add(TRAINING_LANCER_T9);
                templates.add(TRAINING_LANCER_T8);
                templates.add(TRAINING_LANCER_T7);
                templates.add(TRAINING_LANCER_T6);
                templates.add(TRAINING_LANCER_T5);
                templates.add(TRAINING_LANCER_T4);
                templates.add(TRAINING_LANCER_T3);
                templates.add(TRAINING_LANCER_T2);
                templates.add(TRAINING_LANCER_T1);
                yield templates;
            }
            case MARKSMAN -> {
                templates.add(TRAINING_MARKSMAN_T12);
                templates.add(TRAINING_MARKSMAN_T11);
                templates.add(TRAINING_MARKSMAN_T10);
                templates.add(TRAINING_MARKSMAN_T9);
                templates.add(TRAINING_MARKSMAN_T8);
                templates.add(TRAINING_MARKSMAN_T7);
                templates.add(TRAINING_MARKSMAN_T6);
                templates.add(TRAINING_MARKSMAN_T5);
                templates.add(TRAINING_MARKSMAN_T4);
                templates.add(TRAINING_MARKSMAN_T3);
                templates.add(TRAINING_MARKSMAN_T2);
                templates.add(TRAINING_MARKSMAN_T1);
                yield templates;
            }
        };
    }

    private boolean performMaximumTraining(QueueSlot queue) {
        logInfo(routineLogTrainingLine("Training maximum troops (no appointment constraints)."));

        if (!ministryAppointmentEnabled && prioritizePromotion) {
            return performPromotionPriorityTraining(queue);
        } else {
            if (selectHighestUnlockedTroopLevel(troopTypeBeingTrained) != -1) {
                pressTrainButton();
                return true;
            }
        }
        return false;
    }



private void manageNoQueuesSelected() {
        logInfo(routineLogTrainingLine("Zero troop types selected for training. Disabling task."));
        setRecurring(false);
    }

private QueueSlot inspectForTrainingTime(
            AreaData queueArea,
            TroopTypeShape troopType,
            OcrSettingsData[] settingsToTry) {

        ResilientOcrExecutor<LocalDateTime> frameReader =
                new ResilientOcrExecutor<>(provider.reusingLastFrame());
        for (OcrSettingsData ocrPreset : settingsToTry) {
            try {
                LocalDateTime readyAt = frameReader.attemptRecognition(
                        queueArea,
                        3,
                        10,
                        ocrPreset,
                        text -> TrainingSidebarRow.timer(text) != null,
                        text -> LocalDateTime.now().plus(TrainingSidebarRow.timer(text)));

                if (readyAt != null) {
                    logInfo(routineLogTrainingLine(troopType + " training ready at: " + readyAt.format(DATETIME_FORMATTER)));
                    return new QueueSlot(troopType, QueueMood.TRAINING, readyAt);
                }
            } catch (Exception e) {
                TaskControlSignals.rethrowControlSignal(e);
                logWarning(routineLogTrainingLine("Error extracting training time: " + e.getMessage()));
            }
        }

        // Unknown rows are retried; only a row still unknown afterwards is a warning.
        logInfo(routineLogTrainingLine("Could not determine state for " + troopType.name() + " queue"));
        return new QueueSlot(troopType, QueueMood.UNKNOWN, null);
    }

private boolean reachSunfireCastleTab() {
        logInfo(routineLogTrainingLine("Moving to Sunfire Castle tab"));

        if (!pressEventsButton()) {
            return false;
        }

        dismissPopupsFlow();

        ImageSearchResultData sunfireCastle = templateSearchHelper.locatePattern(
                EVENTS_SUNFIRE_TAB,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (sunfireCastle.isFound()) {
            tapInside(sunfireCastle.getPoint(), sunfireCastle.getPoint(), 1, 500);
            return true;
        }

        return seekSunfireCastleWithSwipe();
    }

private boolean manageUpgradingQueues(List<QueueSlot> queues) {
        boolean anyUpgrading = queues.stream()
                .anyMatch(q -> q.status() == QueueMood.UPGRADING);

        if (anyUpgrading) {
            LocalDateTime now = LocalDateTime.now();
            List<LocalDateTime> trainingCompletions = queues.stream()
                    .filter(q -> q.status() == QueueMood.TRAINING)
                    .map(QueueSlot::readyAt)
                    .filter(Objects::nonNull)
                    .toList();
            LocalDateTime cityBuildRun = nextCityBuildRun().orElse(null);
            LocalDateTime constructionCheck = earliestReservationCheck().orElse(null);
            LocalDateTime nextCheck = selectUpgradingWakeup(
                    now, trainingCompletions, cityBuildRun, constructionCheck);

            logInfo(routineLogTrainingLine(
                    "At least one queue UPGRADING. Planning next run for: "
                            + nextCheck.format(DATETIME_FORMATTER)
                            + " (earliest known training/construction event; 10-minute fallback only if unknown)."));

            scheduleNextRun(nextCheck);
            return true;
        }

        return false;
    }

private Optional<LocalDateTime> nextCityBuildRun() {
        if (profile == null || profile.getId() == null) {
            return Optional.empty();
        }

        TaskStateData cityBuildState = TaskManagementService.shared().lookupTaskState(
                profile.getId(), TpDailyTaskEnum.CITY_UPGRADE_FURNACE.getId());
        if (cityBuildState == null || !cityBuildState.isScheduled()) {
            return Optional.empty();
        }
        return Optional.ofNullable(cityBuildState.getNextExecutionTime());
    }

static LocalDateTime selectUpgradingWakeup(
        LocalDateTime now,
        Collection<LocalDateTime> trainingCompletions,
        LocalDateTime cityBuildRun,
        LocalDateTime constructionCheck) {
        LocalDateTime fallback = now.plusMinutes(UPGRADING_RESCHEDULE_MINUTES_VALUE);
        return Stream.concat(
                        trainingCompletions == null ? Stream.empty() : trainingCompletions.stream(),
                        Stream.of(cityBuildRun, constructionCheck))
                .filter(Objects::nonNull)
                .filter(candidate -> candidate.isAfter(now))
                .min(LocalDateTime::compareTo)
                .orElse(fallback);
    }

private List<QueueSlot> filterReadyQueuesFlow(List<QueueSlot> queues) {
        return queues.stream()
                .filter(q -> q.status() == QueueMood.COMPLETE || q.status() == QueueMood.IDLE)
                .filter(q -> !isReservedForConstruction(q.type()))
                .toList();
    }

    private boolean reopenTrainingCamp(TroopTypeShape type) {
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        marchHelper.openLeftMenuCitySection(true);
        AreaData areaToTap = TrainingSidebarRow.textArea(scanSidebarForRow(type));
        if (areaToTap == null) {
            return false;
        }
        openCampFromRow(areaToTap);
        return openUpTrainingInterface() && campTitleMatches(type);
    }

private void trainSingleQueueFlow(QueueSlot queue) {
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        marchHelper.openLeftMenuCitySection(true);

        AreaData areaToTap = TrainingSidebarRow.textArea(scanSidebarForRow(queue.type()));
        if (areaToTap == null) {
            // Tapping a remembered position could open a different building.
            logWarning(routineLogTrainingLine(queue.type().name()
                    + " row icon not found in the sidebar; training not started"));
            unresolvedQueueRow = true;
            return;
        }

        logInfo(routineLogTrainingLine("Preparing to train " + queue.type().name()));
        openCampFromRow(areaToTap);

        if (!openUpTrainingInterface()) {
            manageTrainingButtonNotFound(queue);
            return;
        }

        performTrainingForQueue(queue);
    }

private void openCampFromRow(AreaData row) {
        tapInside(row.topLeft(), row.bottomRight(), 1, CAMP_CAMERA_SETTLE_MS);
        tapInside(TRAINING_CAMP_TAP_MIN_VALUE, TRAINING_CAMP_TAP_MAX_VALUE, 10, 100);
    }

private void resetTabPositionFlow() {
        for (int i = 0; i < TAB_RESET_SWIPES_VALUE; i++) {
            swipe(TAB_SWIPE_RIGHT_START_VALUE, TAB_SWIPE_RIGHT_END_VALUE);
            sleepTask(100);

        }
        sleepTask(300);

    }

private boolean manageSoonReadyQueue(List<QueueSlot> queues) {
        Optional<QueueSlot> soonReady = queues.stream()
                .filter(q -> q.status() == QueueMood.TRAINING && q.readyAt() != null)
                .filter(q -> !isReservedForConstruction(q.type()))
                .filter(q -> Duration.between(LocalDateTime.now(), q.readyAt())
                        .toMinutes() <= SOON_READY_THRESHOLD_MINUTES_VALUE)
                .findFirst();

        if (soonReady.isPresent()) {
            QueueSlot queue = soonReady.get();
            logInfo(routineLogTrainingLine(String.format("Queue %s ready in <%d minutes. Planning next run to %s",
                    queue.type().name(),
                    SOON_READY_THRESHOLD_MINUTES_VALUE,
                    queue.readyAt().format(DATETIME_FORMATTER))));

            scheduleNextRun(queue.readyAt());
            return true;
        }

        return false;
    }

    private static final long DEFAULT_BUILDING_UPGRADE_COOLDOWN_MINUTES = 30L;
    private static final Map<String, LocalDateTime> UPGRADING_BUILDING_COOLDOWNS = new ConcurrentHashMap<>();
    private static final OcrSettingsData UNFILTERED_ALPHA_SETTINGS = OcrSettingsData.builder()
            .setAllowedChars("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ")
            .build();

private boolean isReservedForConstruction(TroopTypeShape type) {
        return reservationUntil(type).isPresent();
    }

private Optional<LocalDateTime> reservationUntil(TroopTypeShape type) {
        ConstructionBlockerRegistry.Consumer consumer = switch (type) {
            case INFANTRY -> ConstructionBlockerRegistry.Consumer.INFANTRY;
            case LANCER -> ConstructionBlockerRegistry.Consumer.LANCER;
            case MARKSMAN -> ConstructionBlockerRegistry.Consumer.MARKSMAN;
        };
        Optional<LocalDateTime> registryLock = ConstructionBlockerRegistry.reservationFor(profile, consumer)
                .map(ConstructionBlockerRegistry.Reservation::retryAt)
                .map(this::normalizeConstructionRetry);
        Optional<LocalDateTime> detectedUpgrade = upgradingCooldownUntil(type);
        if (registryLock.isPresent() && detectedUpgrade.isPresent()) {
            return Optional.of(registryLock.get().isAfter(detectedUpgrade.get())
                    ? registryLock.get() : detectedUpgrade.get());
        }
        return registryLock.isPresent() ? registryLock : detectedUpgrade;
    }

private String buildingCooldownKey(TroopTypeShape type) {
        long profileId = profile != null && profile.getId() != null ? profile.getId() : -1L;
        return profileId + ":" + type.name();
    }

private Optional<LocalDateTime> upgradingCooldownUntil(TroopTypeShape type) {
        String key = buildingCooldownKey(type);
        LocalDateTime until = UPGRADING_BUILDING_COOLDOWNS.get(key);
        if (until == null) {
            return Optional.empty();
        }
        if (!until.isAfter(LocalDateTime.now())) {
            UPGRADING_BUILDING_COOLDOWNS.remove(key, until);
            return Optional.empty();
        }
        return Optional.of(until);
    }

private LocalDateTime recordBuildingUpgradingCooldown(TroopTypeShape type) {
        LocalDateTime now = LocalDateTime.now();
        Duration campRemaining = readCampUpgradeRemaining(type);
        LocalDateTime until = buildingUpgradeCooldown(now, campRemaining, nextCityBuildRun().orElse(null));
        UPGRADING_BUILDING_COOLDOWNS.put(buildingCooldownKey(type), until);
        return until;
    }

    /**
     * The camp's own countdown is ground truth for when training can resume.
     * Without it, wait for the next City Upgrade visit, which used to be the
     * only signal and could leave a camp idle for hours after it finished.
     */
    static LocalDateTime buildingUpgradeCooldown(LocalDateTime now, Duration campRemaining, LocalDateTime cityBuildRun) {
        if (campRemaining != null) {
            return now.plus(campRemaining).plus(CampUpgradeRow.SETTLE);
        }
        if (cityBuildRun != null && cityBuildRun.isAfter(now.plusMinutes(UPGRADING_RESCHEDULE_MINUTES_VALUE))) {
            return cityBuildRun;
        }
        return now.plusMinutes(DEFAULT_BUILDING_UPGRADE_COOLDOWN_MINUTES);
    }

private Duration readCampUpgradeRemaining(TroopTypeShape type) {
        for (CampUpgradeRow row : CampUpgradeRow.ROWS) {
            try {
                String title = emuManager.readText(EMULATOR_NUMBER,
                        row.title().topLeft(), row.title().bottomRight(), PALE_BLUE_TITLE, true);
                if (!CampUpgradeRow.titleNamesCamp(title, type.name())) {
                    continue;
                }
                String timer = emuManager.readText(EMULATOR_NUMBER,
                        row.timer().topLeft(), row.timer().bottomRight(), WHITE_DAY_DURATION, true);
                Duration remaining = BuildingQueueTimer.parse(timer);
                logInfo(routineLogTrainingLine(type + " camp upgrade row '" + title.trim() + "' timer '"
                        + (timer == null ? "" : timer.trim()) + "' -> "
                        + (remaining == null ? "unreadable" : GameTimeUtils.formatDuration(remaining))));
                return remaining;
            } catch (Exception e) {
                TaskControlSignals.rethrowControlSignal(e);
                logWarning(routineLogTrainingLine("Could not read Building Queue row for " + type
                        + " camp upgrade: " + e.getMessage()));
                return null;
            }
        }
        logInfo(routineLogTrainingLine(type + " camp upgrade is not in the visible Building Queue rows;"
                + " waiting for City Upgrade instead"));
        return null;
    }

private LocalDateTime normalizeConstructionRetry(LocalDateTime retryAt) {
        LocalDateTime minimumRetry = LocalDateTime.now().plusMinutes(TRAINING_BUTTON_RETRY_MINUTES_VALUE);
        return retryAt.isAfter(minimumRetry) ? retryAt : minimumRetry;
}

private Optional<LocalDateTime> earliestReservationCheck() {
        return enabledTroopTypes.stream()
                .map(this::reservationUntil)
                .flatMap(Optional::stream)
                .min(LocalDateTime::compareTo);
    }

/**
 * An unread queue may be idle. Any later plan would leave it unchecked until then,
 * so an unresolved row caps the next run at the short retry.
 */
static LocalDateTime capForUnresolvedRow(LocalDateTime planned, LocalDateTime now, boolean unresolvedRow) {
        if (!unresolvedRow) {
            return planned;
        }
        LocalDateTime retry = now.plusMinutes(TRAINING_BUTTON_RETRY_MINUTES_VALUE);
        return planned == null || planned.isAfter(retry) ? retry : planned;
    }

private void scheduleNextRun(LocalDateTime planned) {
        LocalDateTime next = capForUnresolvedRow(planned, LocalDateTime.now(), unresolvedQueueRow);
        if (!Objects.equals(next, planned)) {
            logWarning(routineLogTrainingLine("Expected every enabled camp row in the City sidebar; at least one"
                    + " row was missing or unreadable. Next run " + next.format(DATETIME_FORMATTER)
                    + " instead of " + (planned == null ? "none" : planned.format(DATETIME_FORMATTER))
                    + "; snapshot=" + (unresolvedQueueSnapshot == null ? "none" : unresolvedQueueSnapshot)));
        }
        reschedule(next);
    }

private void manageNoReadyQueues() {
        logInfo(routineLogTrainingLine("Zero queues are ready for training. Planning next run check shortly."));
        scheduleNextRun(LocalDateTime.now().plusMinutes(TRAINING_BUTTON_RETRY_MINUTES_VALUE));
    }

private void inputTroopCountFlow(int count) {
        tapInside(TROOP_COUNT_INPUT_MIN_VALUE, TROOP_COUNT_INPUT_MAX_VALUE, 1, 100);
        emuManager.clearText(EMULATOR_NUMBER, 6);
        emuManager.writeText(EMULATOR_NUMBER, count + "\n");
        sleepTask(1000);

    }

private void buildQueuesListFlow() {
        enabledTroopTypes = new ArrayList<>();
        unresolvedQueueRow = false;
        unresolvedQueueSnapshot = null;

        if (trainInfantry) {
            enabledTroopTypes.add(TroopTypeShape.INFANTRY);
        }
        if (trainLancer) {
            enabledTroopTypes.add(TroopTypeShape.LANCER);
        }
        if (trainMarksman) {
            enabledTroopTypes.add(TroopTypeShape.MARKSMAN);
        }
    }

private String formatDurationFlow(Duration duration) {
        return String.format("%02d:%02d:%02d",
                duration.toHours(),
                duration.toMinutesPart(),
                duration.toSecondsPart());
    }

private boolean pressEventsButton() {
        ImageSearchResultData eventsButton = templateSearchHelper.locatePattern(
                HOME_EVENTS_BUTTON,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (!eventsButton.isFound()) {
            logWarning(routineLogTrainingLine("Events button not detected"));
            return false;
        }

        tapInside(eventsButton);
        sleepTask(1000);

        return true;
    }

private static SidebarDestination campRow(TroopTypeShape troopType) {
        return switch (troopType) {
            case INFANTRY -> SidebarDestination.INFANTRY_CAMP;
            case LANCER -> SidebarDestination.LANCER_CAMP;
            case MARKSMAN -> SidebarDestination.MARKSMAN_CAMP;
        };
    }

/** Locates the camp row in the last captured frame; {@code null} when its icon is not visible. */
private AreaData locateQueueRow(TroopTypeShape troopType) {
        RawImageData frame = emuManager.peekLastFrame(EMULATOR_NUMBER);
        if (frame == null) {
            return null;
        }
        ImageSearchResultData icon = emuManager.locatePattern(
                EMULATOR_NUMBER,
                frame,
                campRow(troopType).rowIcon(),
                TrainingSidebarRow.ICON_COLUMN.topLeft(),
                TrainingSidebarRow.ICON_COLUMN.bottomRight(),
                TrainingSidebarRow.ICON_THRESHOLD);
        return TrainingSidebarRow.textArea(icon);
    }

/** Scrolls the City sidebar until the camp row icon is visible, or reports a miss. */
private ImageSearchResultData scanSidebarForRow(TroopTypeShape troopType) {
        ImageSearchResultData hit = navigationHelper.findSidebarRow(campRow(troopType));
        return hit == null ? ImageSearchResultData.miss() : hit;
    }

private QueueSlot inspectQueueState(TroopTypeShape troopType) {
        AreaData effectiveArea = locateQueueRow(troopType);
        if (effectiveArea == null) {
            logInfo(routineLogTrainingLine(troopType.name() + " row icon is not visible in the sidebar; state unknown"));
            return new QueueSlot(troopType, QueueMood.UNKNOWN, null);
        }
        OcrSettingsData[] keywordSettings = {
                WHITE_SETTINGS,
                ORANGE_SETTINGS,
                GREEN_TEXT_SETTINGS,
                UNFILTERED_ALPHA_SETTINGS
        };

        QueueSlot stateInfo = inspectForStateKeywords(effectiveArea, troopType, keywordSettings);
        if (stateInfo != null) {
            return stateInfo;
        }

        OcrSettingsData[] durationSettings = {
                WHITE_DURATION
        };
        return inspectForTrainingTime(effectiveArea, troopType, durationSettings);
    }

private void dismissPopupsFlow() {
        tapInside(POPUP_DISMISS_MIN_VALUE, POPUP_DISMISS_MAX_VALUE, 5, 200);
    }

private void pressTrainButton() {
        ImageSearchResultData trainButton = templateSearchHelper.locatePattern(
                TRAINING_TRAIN_BUTTON,
                SearchConfigConstants.DEFAULT_SINGLE);

        if (trainButton.isFound()) {
            tapInside(trainButton.getPoint(), trainButton.getPoint(), 1, 500);

            emuManager.captureScreen(EMULATOR_NUMBER);
            ImageSearchResultData replenishAll = templateSearchHelper.locatePattern(
                    REPLENISH_ALL_BUTTON,
                    SearchConfigConstants.DEFAULT_SINGLE);

            if (replenishAll.isFound()) {
                logInfo(routineLogTrainingLine("Filling resources."));
                tapInside(replenishAll.getPoint(), replenishAll.getPoint(), 1, 300);
                sleepTask(300);
                PointData replenishConfirm = new PointData(442, 1064);
                tapInside(replenishConfirm, replenishConfirm, 3, 100);
                tapInside(trainButton.getPoint(), trainButton.getPoint(), 1, 500);
            }
        } else {
            logWarning(routineLogTrainingLine("Train button not detected."));
        }
    }

private boolean performPromotion(TemplatesEnum template, ImageSearchResultData promoteButton) {
        logInfo(routineLogTrainingLine("Executing promotion for: " + template.name()));
        tapInside(promoteButton.getPoint(), promoteButton.getPoint());
        sleepTask(300);

        tapNear(PROMOTION_CONFIRM_POINT_VALUE);
        sleepTask(300);


        logInfo(routineLogTrainingLine("Promotion confirmed for: " + template.name()));
        return true;
    }

private List<QueueSlot> inspectAllQueues() {
        marchHelper.openLeftMenuSection(true);
        try {
            List<QueueSlot> result = new ArrayList<>();

            emuManager.captureScreen(EMULATOR_NUMBER);

            for (int i = 0; i < enabledTroopTypes.size(); i++) {
                TroopTypeShape troopType = enabledTroopTypes.get(i);

                Optional<LocalDateTime> cooldownUntil = reservationUntil(troopType);
                if (cooldownUntil.isPresent()) {
                    logInfo(routineLogTrainingLine("Skipping " + troopType.name()
                            + " queue inspection (building upgrading until "
                            + cooldownUntil.get().format(DATETIME_FORMATTER) + ")"));
                    result.add(new QueueSlot(troopType, QueueMood.UPGRADING, null));
                    continue;
                }

                logInfo(routineLogTrainingLine("Analyzing queue for " + troopType.name()));
                QueueSlot queueInfo = inspectQueueState(troopType);
                result.add(queueInfo);
            }

            return retryUnknownQueuesFlow(result);
        } finally {
            marchHelper.closeLeftMenu();
        }
    }
}
