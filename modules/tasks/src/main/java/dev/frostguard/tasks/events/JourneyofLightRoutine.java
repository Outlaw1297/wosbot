package dev.frostguard.tasks.events;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.NavigationHelper.DealsDestinationResult;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;

import java.awt.image.BufferedImage;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

public class JourneyofLightRoutine extends DelayedTask {

    private static final PointData EVENT_STATUS_TOP_LEFT = new PointData(35, 275);
    private static final PointData EVENT_STATUS_BOTTOM_RIGHT = new PointData(685, 405);
    /** Includes Employ Expedition Teams slots and Dispatch All / Complete All. */
    private static final PointData EVENT_QUEUES_TOP_LEFT = new PointData(40, 980);
    private static final PointData EVENT_QUEUES_BOTTOM_RIGHT = new PointData(690, 1220);
    /** Focused fallback when the tall queue band OCR drops "Dispatch All". */
    private static final PointData DISPATCH_ALL_OCR_TOP_LEFT = new PointData(40, 1140);
    private static final PointData DISPATCH_ALL_OCR_BOTTOM_RIGHT = new PointData(320, 1240);
    /**
     * Dia 2026-12-13 event-status: BUTTON_LABEL_SETTINGS (SINGLE_LINE) returned
     * garbage on both the title band and the tall queue band; SPARSE recovered
     * "Journey of Light", "Employ Expedition Teams", and "Dispatch All".
     */
    private static final OcrSettingsData EVENT_PANEL_SETTINGS = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SPARSE)
            .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
            .build();
    /**
     * Queue countdown glyphs are white on dark card fills. Isolation helps, but
     * the slender colon/digits also OCR without isolation when the band is tight.
     */
    private static final OcrSettingsData QUEUE_TIMER_SETTINGS = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .isolateForeground(true)
            .targetColor(java.awt.Color.WHITE)
            .build();
    private static final OcrSettingsData QUEUE_TIMER_FALLBACK_SETTINGS = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789:")
            .build();
    private static final OcrSettingsData DIALOG_TEXT_SETTINGS = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.SPARSE)
            .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789,. ")
            .build();
    private static final int EVENT_STATUS_ATTEMPTS = 3;
    private static final long EVENT_STATUS_RETRY_DELAY_MS = 250L;
    private static final int ASSEMBLE_MAX_ROUNDS = 8;

    private int consecutiveNavigationFailures;
    private ResilientOcrExecutor<LocalDateTime> textHelper;
    private boolean unlockSecondQueue;
    private boolean unlockThirdQueue;
    private boolean assembleChests;

    public JourneyofLightRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected void execute() {
        unlockSecondQueue = Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.JOURNEY_OF_LIGHT_UNLOCK_SECOND_QUEUE_BOOL, Boolean.class));
        unlockThirdQueue = Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.JOURNEY_OF_LIGHT_UNLOCK_THIRD_QUEUE_BOOL, Boolean.class));
        assembleChests = Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.JOURNEY_OF_LIGHT_ASSEMBLE_CHESTS_BOOL, Boolean.class));

        DealsDestinationResult destination = locateJourneyOfLight();
        if (destination == DealsDestinationResult.TAB_ABSENT) {
            leaveInactiveEvent();
            return;
        }
        if (destination != DealsDestinationResult.REACHED) {
            scheduleNavigationRetry("Journey of Light screen was not verified", "event-navigation");
            return;
        }

        this.textHelper = new ResilientOcrExecutor<>(provider);

        JourneyOfLightEventStatus eventStatus = readEventStatus();
        if (eventStatus == JourneyOfLightEventStatus.UNKNOWN) {
            scheduleNavigationRetry("event status OCR remained unknown after retries", "event-status");
            return;
        }
        consecutiveNavigationFailures = 0;
        if (eventStatus == JourneyOfLightEventStatus.ENDED) {
            logInfo("Journey of Light event has ended. Rescheduling to next reset.");
            reschedule(GameTimeUtils.dailyResetTime());
            return;
        }

        unlockConfiguredQueues();
        claimThenDispatchReadyQueues();

        List<LocalDateTime> queueTimes = readQueueCompletionTimes();
        QueueSchedule queueSchedule = resolveQueueSchedule(LocalDateTime.now(), queueTimes);
        if (queueSchedule.incomplete()) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "journeyoflight", "queue-timer", profile);
            logWarning("Journey of Light queue scan was incomplete; retrying at "
                    + queueSchedule.nextCheck().format(DATETIME_FORMATTER) + "; " + snapshot + ".");
        } else {
            logInfo("Journey of Light next queue completion at "
                    + queueSchedule.nextCheck().format(DATETIME_FORMATTER));
        }
        reschedule(queueSchedule.nextCheck());

        if (assembleChests) {
            assembleAvailableChests();
        }

        sleepTask(200);
        checkAndClaimFreeWatches();
        for (int i = 0; i < 3; i++) {
            sleepTask(500);
            pressBack();
        }
    }

    private void unlockConfiguredQueues() {
        if (!unlockSecondQueue && !unlockThirdQueue) {
            return;
        }
        JourneyOfLightLayout.QueueSlot[] slots = JourneyOfLightLayout.queueSlots();
        if (unlockSecondQueue) {
            tryUnlockQueue(slots[1], JourneyOfLightLayout.SECOND_QUEUE_GEM_COST);
        }
        if (unlockThirdQueue) {
            tryUnlockQueue(slots[2], JourneyOfLightLayout.THIRD_QUEUE_GEM_COST);
        }
    }

    private void tryUnlockQueue(JourneyOfLightLayout.QueueSlot slot, int expectedGemCost) {
        String label = readAreaText(slot.labelBand(), EVENT_PANEL_SETTINGS);
        if (!JourneyOfLightLayout.slotLooksEmployable(label)) {
            logInfo("Journey of Light queue " + slot.number()
                    + " is not waiting for Employ (label='" + label + "'); skipping unlock");
            return;
        }

        tapNear(slot.tap(), 10);
        sleepTask(900);

        String dialog = readAreaText(JourneyOfLightLayout.EMPLOY_CONFIRM_BODY, DIALOG_TEXT_SETTINGS);
        Integer cost = JourneyOfLightLayout.parseEmployGemCost(dialog);
        if (cost == null || cost.intValue() != expectedGemCost) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "journeyoflight", "employ-confirm", profile);
            logWarning("Journey of Light queue " + slot.number()
                    + " Employ dialog cost mismatch; expected " + expectedGemCost
                    + " gems, OCR='" + dialog + "' parsed=" + cost + "; cancelling; " + snapshot + ".");
            tapInside(JourneyOfLightLayout.EMPLOY_CANCEL_BUTTON);
            sleepTask(500);
            return;
        }

        tapInside(JourneyOfLightLayout.EMPLOY_CONFIRM_BUTTON);
        sleepTask(1000);
        logInfo("Journey of Light unlocked queue " + slot.number() + " for " + expectedGemCost + " gems");
    }

    /**
     * Finished expeditions show green Claim All on the left primary control;
     * after claim, that control becomes blue Dispatch All. Grey means waiting.
     */
    private void claimThenDispatchReadyQueues() {
        BufferedImage frame = captureFrame("claim-or-dispatch color");
        if (frame == null) {
            return;
        }

        if (JourneyOfLightLayout.isClaimAllEnabled(frame)) {
            tapInside(JourneyOfLightLayout.DISPATCH_ALL_TOP_LEFT, JourneyOfLightLayout.DISPATCH_ALL_BOTTOM_RIGHT, 5, 200);
            sleepTask(1200);
            logInfo("Journey of Light Claim All tapped");
            // Reward overlays can cover Dispatch All briefly after Claim.
            frame = captureFrame("dispatch-all after claim");
            if (frame != null && !JourneyOfLightLayout.isDispatchAllEnabled(frame)) {
                tapNear(new PointData(360, 700), 25);
                sleepTask(700);
                frame = captureFrame("dispatch-all after claim dismiss");
            }
            if (frame == null) {
                return;
            }
        }

        if (!JourneyOfLightLayout.isDispatchAllEnabled(frame)) {
            logInfo("Journey of Light Dispatch All is not enabled");
            return;
        }
        tapInside(JourneyOfLightLayout.DISPATCH_ALL_TOP_LEFT, JourneyOfLightLayout.DISPATCH_ALL_BOTTOM_RIGHT, 5, 200);
        sleepTask(800);
        logInfo("Journey of Light Dispatch All tapped");
    }

    private LocalDateTime readQueueTimer(JourneyOfLightLayout.QueueSlot slot) {
        // Plain digit OCR keeps anti-aliased colons; pure-white isolation often drops them.
        LocalDateTime plain = textHelper.attemptRecognition(
                slot.timerBand().topLeft(),
                slot.timerBand().bottomRight(),
                2,
                150L,
                QUEUE_TIMER_FALLBACK_SETTINGS,
                GameTimeUtils::isAcceptedFormat,
                text -> LocalDateTime.now().plus(GameTimeUtils.parseDuration(text)));
        if (plain != null) {
            return plain;
        }
        return textHelper.attemptRecognition(
                slot.timerBand().topLeft(),
                slot.timerBand().bottomRight(),
                2,
                150L,
                QUEUE_TIMER_SETTINGS,
                GameTimeUtils::isAcceptedFormat,
                text -> LocalDateTime.now().plus(GameTimeUtils.parseDuration(text)));
    }

    private List<LocalDateTime> readQueueCompletionTimes() {
        List<LocalDateTime> queueTimes = new ArrayList<>();
        for (JourneyOfLightLayout.QueueSlot slot : JourneyOfLightLayout.queueSlots()) {
            LocalDateTime nextQueueTime = readQueueTimer(slot);

            if (nextQueueTime != null) {
                queueTimes.add(nextQueueTime);
                logInfo("Journey of Light queue " + slot.number() + " completes in "
                        + GameTimeUtils.formatCountdown(nextQueueTime));
                continue;
            }

            String label = readAreaText(slot.labelBand(), EVENT_PANEL_SETTINGS);
            if (JourneyOfLightLayout.slotLooksEmployable(label)
                    || JourneyOfLightLayout.slotLooksClaimable(label)
                    || (!JourneyOfLightLayout.slotLooksTimed(label) && label != null && !label.isBlank())) {
                logDebug("Journey of Light queue " + slot.number()
                        + " has no duration timer (label='" + label + "')");
                continue;
            }

            logDebug("Journey of Light queue " + slot.number() + " timer was unreadable; label='" + label + "'");
            queueTimes.add(null);
        }
        return queueTimes;
    }

    private void assembleAvailableChests() {
        tapNear(JourneyOfLightLayout.MY_TREASURES_TAB, 8);
        sleepTask(900);

        int assembled = 0;
        for (int round = 0; round < ASSEMBLE_MAX_ROUNDS; round++) {
            BufferedImage frame = captureFrame("assemble color");
            if (frame == null) {
                break;
            }

            AreaData target = null;
            for (AreaData button : JourneyOfLightLayout.TREASURE_ASSEMBLE_BUTTONS) {
                if (JourneyOfLightLayout.isAssembleEnabled(frame, button)) {
                    target = button;
                    break;
                }
            }
            if (target == null) {
                logInfo("Journey of Light My Treasures has no blue Assemble control left");
                break;
            }

            tapInside(target);
            sleepTask(900);

            tapInside(JourneyOfLightLayout.ASSEMBLE_CONFIRM_MAX);
            sleepTask(350);
            tapInside(JourneyOfLightLayout.ASSEMBLE_CONFIRM_BUTTON);
            sleepTask(1000);
            assembled++;
            logInfo("Journey of Light assembled chests (round " + assembled + ")");
        }

        tapNear(JourneyOfLightLayout.JOURNEY_TAB, 8);
        sleepTask(600);
    }

    private BufferedImage captureFrame(String context) {
        try {
            RawImageData raw = emuManager.captureScreen(EMULATOR_NUMBER);
            return ImageConverter.toBufferedImage(raw);
        } catch (RuntimeException failure) {
            logWarning("Journey of Light could not capture frame for " + context + ": " + failure.getMessage());
            return null;
        }
    }

    private String readAreaText(AreaData area, OcrSettingsData settings) {
        return readNonBlankText(area.topLeft(), area.bottomRight(), settings);
    }

    private JourneyOfLightEventStatus readEventStatus() {
        String statusText = readNonBlankText(EVENT_STATUS_TOP_LEFT, EVENT_STATUS_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);
        JourneyOfLightEventStatus status = JourneyOfLightEventStatus.classify(statusText, null);
        if (status == JourneyOfLightEventStatus.ENDED) {
            return status;
        }

        String queueText = readNonBlankText(EVENT_QUEUES_TOP_LEFT, EVENT_QUEUES_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);
        JourneyOfLightEventStatus combined = JourneyOfLightEventStatus.classify(statusText, queueText);
        if (combined == JourneyOfLightEventStatus.UNKNOWN) {
            String dispatchText = readNonBlankText(
                    DISPATCH_ALL_OCR_TOP_LEFT, DISPATCH_ALL_OCR_BOTTOM_RIGHT, EVENT_PANEL_SETTINGS);
            combined = JourneyOfLightEventStatus.classify(statusText, queueText + " " + dispatchText);
            if (combined == JourneyOfLightEventStatus.UNKNOWN) {
                logInfo("Journey of Light status OCR inconclusive; status='" + statusText
                        + "' queues='" + queueText + "' dispatch='" + dispatchText + "'");
            }
        }
        return combined;
    }

    private String readNonBlankText(PointData topLeft, PointData bottomRight, OcrSettingsData settings) {
        for (int attempt = 0; attempt < EVENT_STATUS_ATTEMPTS; attempt++) {
            String text = stringHelper.attemptRecognition(
                    topLeft,
                    bottomRight,
                    1,
                    EVENT_STATUS_RETRY_DELAY_MS,
                    settings,
                    value -> value != null && !value.isBlank(),
                    String::trim);
            if (text != null && !text.isBlank()) {
                return text;
            }
            if (attempt + 1 < EVENT_STATUS_ATTEMPTS) {
                sleepTask(EVENT_STATUS_RETRY_DELAY_MS);
            }
        }
        return "";
    }

    DealsDestinationResult locateJourneyOfLight() {
        return navigationHelper.openJourneyOfLight();
    }

    LocalDateTime inactiveRecheck() {
        return GameTimeUtils.dailyResetTime();
    }

    private void leaveInactiveEvent() {
        consecutiveNavigationFailures = 0;
        LocalDateTime nextCheck = inactiveRecheck();
        reschedule(nextCheck);
        logInfo("Journey of Light is not active. Its tab was not on the Deals strip after scrolling. "
                + "Next check at " + nextCheck.format(DATETIME_FORMATTER));
    }

    private void scheduleNavigationRetry(String reason, String type) {
        consecutiveNavigationFailures++;
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime retryAt = JourneyOfLightRetryPolicy.retryAt(
                now, GameTimeUtils.dailyResetTime(), consecutiveNavigationFailures);
        String snapshot = TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "journeyoflight", type, profile);
        if (consecutiveNavigationFailures >= JourneyOfLightRetryPolicy.MAX_CONSECUTIVE_FAILURES) {
            logWarning("Journey of Light state is unknown after " + consecutiveNavigationFailures
                    + " consecutive failures: " + reason + "; retrying at next reset "
                    + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + ".");
            consecutiveNavigationFailures = 0;
        } else {
            logWarning("Journey of Light state is unknown after " + consecutiveNavigationFailures
                    + " consecutive failure(s): " + reason + "; retrying at "
                    + retryAt.format(DATETIME_FORMATTER) + "; " + snapshot + ".");
        }
        reschedule(retryAt);
    }

    static QueueSchedule resolveQueueSchedule(LocalDateTime now, List<LocalDateTime> queueTimes) {
        LocalDateTime earliest = null;
        boolean incomplete = false;
        boolean anyTimed = false;
        if (queueTimes != null) {
            for (LocalDateTime queueTime : queueTimes) {
                if (queueTime == null) {
                    incomplete = true;
                } else {
                    anyTimed = true;
                    if (earliest == null || queueTime.isBefore(earliest)) {
                        earliest = queueTime;
                    }
                }
            }
        }

        if (anyTimed && !incomplete && earliest != null) {
            return new QueueSchedule(earliest, false);
        }
        if (!anyTimed && !incomplete) {
            // Idle Employ / empty expedition tiles: check again soon for free watches / dispatch.
            return new QueueSchedule(now.plusMinutes(30), false);
        }

        LocalDateTime retryAt = now.plusMinutes(5);
        if (earliest != null && earliest.isAfter(now) && earliest.isBefore(retryAt)) {
            retryAt = earliest;
        }
        return new QueueSchedule(retryAt, true);
    }

    record QueueSchedule(LocalDateTime nextCheck, boolean incomplete) {
    }

    private void checkAndClaimFreeWatches() {
        ImageSearchResultData result = templateSearchHelper.locatePattern(
                TemplatesEnum.JOURNEY_OF_LIGHT_FREE_WATCHES, SearchConfigConstants.DEFAULT_SINGLE);

        if (!result.isFound()) {
            logInfo("No free watches found, skipping claim.");
            return;
        }

        tapInside(result);
        sleepTask(500);

        ImageSearchResultData freeWatch = templateSearchHelper.locatePattern(
                TemplatesEnum.JOURNEY_OF_LIGHT_CLAIM_WATCHES, SearchConfigConstants.DEFAULT_SINGLE);

        if (!freeWatch.isFound()) {
            logInfo("No free watches found, skipping claim.");
            return;
        }

        tapInside(freeWatch);
    }
}
