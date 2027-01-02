package dev.frostguard.tasks.dailies;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Claims VIP daily rewards and renews monthly VIP from the on-screen remaining
 * timer. The 30-day renew uses Obtain more → Buy & Use, then a verified timer.
 */
public class VipRoutine extends DelayedTask {

    private static final boolean DEFAULT_BUY_MONTHLY_VIP_VALUE = false;
    private static final int PURCHASE_RETRY_MINUTES = 15;
    private static final PointData VIP_MENU_BUTTON_TOP_LEFT_VALUE = new PointData(430, 48);
    private static final PointData VIP_MENU_BUTTON_BOTTOM_RIGHT_VALUE = new PointData(530, 85);
    private static final PointData VIP_EXPIRATION_TIME_TOP_LEFT_MS = new PointData(250, 1160);
    private static final PointData VIP_EXPIRATION_TIME_BOTTOM_RIGHT_MS = new PointData(480, 1220);
    private static final PointData VIP_TIMER_TAP = new PointData(360, 1190);
    private static final PointData DAILY_CHEST_REWARDS_TOP_LEFT_VALUE = new PointData(540, 813);
    private static final PointData DAILY_CHEST_REWARDS_BOTTOM_RIGHT_VALUE = new PointData(624, 835);
    private static final PointData VIP_POINT_REWARDS_TOP_LEFT_VALUE = new PointData(602, 263);
    private static final PointData VIP_POINT_REWARDS_BOTTOM_RIGHT_VALUE = new PointData(650, 293);
    private static final OcrSettingsData TIME_OCR = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .charWhitelist("0123456789d:")
            .build();

    private boolean buyMonthlyVip;
    private LocalDateTime nextMonthlyVipBuyTime;

    public VipRoutine(AccountDescriptor profile, TpDailyTaskEnum tpDailyTask) {
        super(profile, tpDailyTask);
    }

    @Override
    protected void execute() {
        hydrateConfiguration();

        if (!openUpVipMenu()) {
            logWarning(routineLogVipLine("Could not open VIP menu."));
            reschedule(LocalDateTime.now().plusMinutes(PURCHASE_RETRY_MINUTES));
            return;
        }

        Duration remaining = readVipRemaining();
        boolean renewFailed = false;
        if (buyMonthlyVip) {
            renewFailed = !manageMonthlyVipPurchase(remaining);
            remaining = readVipRemaining();
        } else if (remaining != null) {
            storeExpiration(remaining);
        }

        redeemDailyChestRewards();
        redeemVipPointRewards();
        dismissVipMenu();
        if (renewFailed) {
            return;
        }
        queueNextExecution(remaining);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    private boolean manageMonthlyVipPurchase(Duration remaining) {
        logDebug(routineLogVipLine("Handling monthly VIP purchase check"));
        ImageSearchResultData unlockButton = templateSearchHelper.locatePattern(
                TemplatesEnum.VIP_UNLOCK_BUTTON,
                SearchConfigConstants.DEFAULT_SINGLE);
        boolean activateVisible = unlockButton != null && unlockButton.isFound();
        if (!VipRenewPolicy.shouldRenew(remaining, activateVisible)) {
            if (remaining != null) {
                storeExpiration(remaining);
            }
            logInfo(routineLogVipLine("Monthly VIP still has "
                    + (remaining == null ? "an unread timer" : GameTimeUtils.formatDuration(remaining))
                    + " remaining."));
            return remaining != null;
        }

        logInfo(routineLogVipLine("Monthly VIP needs a renew. Remaining="
                + (remaining == null ? "unread" : GameTimeUtils.formatDuration(remaining))
                + ", Activate=" + activateVisible + "."));
        if (!purchaseMonthlyVip(activateVisible ? unlockButton.getPoint() : VIP_TIMER_TAP, remaining)) {
            String snapshot = TaskDiagnosticSnapshots.capture(
                    emuManager, EMULATOR_NUMBER, "vip", "renew-unconfirmed", profile);
            logWarning(routineLogVipLine("VIP renew was not confirmed. Retrying in "
                    + PURCHASE_RETRY_MINUTES + " min. " + snapshot));
            reschedule(LocalDateTime.now().plusMinutes(PURCHASE_RETRY_MINUTES));
            return false;
        }
        return true;
    }

    private boolean purchaseMonthlyVip(PointData openPoint, Duration before) {
        tapNear(openPoint);
        sleepTask(1000);
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        if (obtainMoreVisible(frame)) {
            tapNear(thirtyDayBuy(frame));
            sleepTask(1000);
            frame = emuManager.captureScreen(EMULATOR_NUMBER);
            if (purchaseConfirmVisible(frame) || !obtainMoreVisible(frame)) {
                tapNear(purchaseConfirmTap(frame));
                sleepTask(1200);
            }
        } else if (purchaseConfirmVisible(frame)) {
            tapNear(purchaseConfirmTap(frame));
            sleepTask(1200);
        } else {
            tapNear(VipPurchaseConfirm.FALLBACK_CONFIRM);
            sleepTask(800);
            tapNear(new PointData(360, 785));
            sleepTask(800);
        }
        if (obtainMoreVisible(emuManager.captureScreen(EMULATOR_NUMBER))) {
            tapNear(VipObtainMore.CLOSE);
            sleepTask(500);
        }
        Duration after = readVipRemaining();
        if (!VipRenewPolicy.purchaseConfirmed(before, after)) {
            return false;
        }
        storeExpiration(after);
        logInfo(routineLogVipLine("Monthly VIP purchase confirmed. Remaining "
                + GameTimeUtils.formatDuration(after) + "."));
        return true;
    }

    private Duration readVipRemaining() {
        Duration remaining = durationHelper.attemptRecognition(
                VIP_EXPIRATION_TIME_TOP_LEFT_MS,
                VIP_EXPIRATION_TIME_BOTTOM_RIGHT_MS,
                3,
                200L,
                TIME_OCR,
                GameTimeUtils::isAcceptedFormat,
                GameTimeUtils::parseDuration);
        if (remaining == null) {
            logWarning(routineLogVipLine("Could not read VIP expiration time from screen"));
        }
        return remaining;
    }

    private void storeExpiration(Duration remaining) {
        LocalDateTime calculatedExpirationTime = LocalDateTime.now().plus(remaining);
        nextMonthlyVipBuyTime = calculatedExpirationTime;
        writeProfileSetting(
                ConfigurationKeyEnum.VIP_NEXT_MONTHLY_BUY_TIME_STRING,
                calculatedExpirationTime.toString());
        logInfo(routineLogVipLine(String.format("VIP expiration time stored: %s (expires in %s)",
                calculatedExpirationTime.format(DATETIME_FORMATTER),
                GameTimeUtils.formatCountdown(calculatedExpirationTime))));
    }

    private PointData thirtyDayBuy(RawImageData frame) {
        if (frame == null) {
            return VipObtainMore.FALLBACK_30D_BUY;
        }
        try {
            BufferedImage image = ImageConverter.toBufferedImage(frame);
            return VipObtainMore.thirtyDayBuy(image).orElse(VipObtainMore.FALLBACK_30D_BUY);
        } catch (RuntimeException failure) {
            return VipObtainMore.FALLBACK_30D_BUY;
        }
    }

    private boolean obtainMoreVisible(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        try {
            if (VipObtainMore.thirtyDayBuy(ImageConverter.toBufferedImage(frame)).isPresent()) {
                return true;
            }
        } catch (RuntimeException ignored) {
            // OCR still decides when the orange buttons cannot be read.
        }
        String title = ocr(frame, VipObtainMore.TITLE.topLeft(), VipObtainMore.TITLE.bottomRight());
        String body = ocr(frame, VipObtainMore.BODY.topLeft(), VipObtainMore.BODY.bottomRight());
        return VipObtainMore.mentionsObtainMore(title + " " + body);
    }

    private boolean purchaseConfirmVisible(RawImageData frame) {
        if (frame == null) {
            return false;
        }
        try {
            if (VipPurchaseConfirm.confirmTap(ImageConverter.toBufferedImage(frame)).isPresent()) {
                return true;
            }
        } catch (RuntimeException ignored) {
            // OCR still decides when the orange button cannot be read.
        }
        String title = ocr(frame, VipPurchaseConfirm.TITLE.topLeft(), VipPurchaseConfirm.TITLE.bottomRight());
        String body = ocr(frame, VipPurchaseConfirm.BODY.topLeft(), VipPurchaseConfirm.BODY.bottomRight());
        return VipPurchaseConfirm.mentionsConfirm(title + " " + body);
    }

    private PointData purchaseConfirmTap(RawImageData frame) {
        if (frame == null) {
            return VipPurchaseConfirm.FALLBACK_CONFIRM;
        }
        try {
            return VipPurchaseConfirm.confirmTap(ImageConverter.toBufferedImage(frame))
                    .orElse(VipPurchaseConfirm.FALLBACK_CONFIRM);
        } catch (RuntimeException failure) {
            return VipPurchaseConfirm.FALLBACK_CONFIRM;
        }
    }

    private String ocr(RawImageData frame, PointData topLeft, PointData bottomRight) {
        if (frame == null) {
            return "";
        }
        try {
            String text = OcrEngine.recognizeText(frame, topLeft, bottomRight, OcrSettingsData.forTextBlock());
            return text == null ? "" : text.trim();
        } catch (OcrException | RuntimeException failure) {
            return "";
        }
    }

    private void redeemDailyChestRewards() {
        logInfo(routineLogVipLine("Collecting daily VIP chest rewards"));
        tapInside(
                DAILY_CHEST_REWARDS_TOP_LEFT_VALUE,
                DAILY_CHEST_REWARDS_BOTTOM_RIGHT_VALUE,
                3,
                300);
        sleepTask(500);
        logDebug(routineLogVipLine("Daily chest rewards collected"));
    }

    private void redeemVipPointRewards() {
        logInfo(routineLogVipLine("Collecting VIP point rewards"));
        tapInside(
                VIP_POINT_REWARDS_TOP_LEFT_VALUE,
                VIP_POINT_REWARDS_BOTTOM_RIGHT_VALUE,
                3,
                300);
        sleepTask(500);
        logDebug(routineLogVipLine("VIP point rewards collected"));
    }

    private void hydrateConfiguration() {
        Boolean configuredBuyVip = profile.getConfig(
                ConfigurationKeyEnum.VIP_MONTHLY_BUY_BOOL, Boolean.class);
        this.buyMonthlyVip = configuredBuyVip != null ? configuredBuyVip : DEFAULT_BUY_MONTHLY_VIP_VALUE;
        this.nextMonthlyVipBuyTime = null;
        logDebug(routineLogVipLine("Configuration loaded - Buy monthly VIP: " + buyMonthlyVip));
    }

    private void queueNextExecution(Duration remaining) {
        LocalDateTime nextGameReset = GameTimeUtils.dailyResetTime();
        LocalDateTime nextExecutionTime = nextGameReset;
        if (buyMonthlyVip && remaining != null) {
            LocalDateTime renewAt = VipRenewPolicy.nextCheck(LocalDateTime.now(), remaining);
            if (renewAt.isBefore(nextGameReset)) {
                nextExecutionTime = renewAt;
            }
        } else if (buyMonthlyVip && nextMonthlyVipBuyTime != null
                && nextMonthlyVipBuyTime.isBefore(nextGameReset)) {
            nextExecutionTime = nextMonthlyVipBuyTime;
        }
        logInfo(routineLogVipLine("Next execution scheduled at: "
                + nextExecutionTime.format(DATETIME_FORMATTER)));
        reschedule(nextExecutionTime);
    }

    private String routineLogVipLine(String note) {
        return "VipRoutine | " + note;
    }

    private void dismissVipMenu() {
        logDebug(routineLogVipLine("Closing VIP menu"));
        pressBack();
        sleepTask(500);
    }

    private boolean openUpVipMenu() {
        logDebug(routineLogVipLine("Entering VIP menu"));
        tapInside(VIP_MENU_BUTTON_TOP_LEFT_VALUE, VIP_MENU_BUTTON_BOTTOM_RIGHT_VALUE);
        sleepTask(1000);
        ImageSearchResultData vipMenu = templateSearchHelper.locatePattern(
                TemplatesEnum.VIP_MENU,
                SearchConfigConstants.DEFAULT_SINGLE);
        return vipMenu != null && vipMenu.isFound();
    }
}
