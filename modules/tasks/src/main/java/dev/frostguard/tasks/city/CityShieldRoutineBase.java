package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.schedule.CityShieldSchedule;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.service.CityShieldService;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.ImageConverter;

/**
 * Shared City Bonus → Wars open / read / apply steps for maintain and event shield tasks.
 */
abstract class CityShieldRoutineBase extends DelayedTask {

    private static final int OPEN_SETTLE_MS = 900;
    private static final int APPLY_SETTLE_MS = 1_200;
    private static final int BUY_SETTLE_MS = 1_000;
    private static final int TITLE_THRESHOLD = 78;
    private static final int CATALOG_SCROLL_ATTEMPTS = 3;
    private static final int CATALOG_SCROLL_MS = 450;
    private static final PointData CATALOG_SCROLL_FROM = new PointData(360, 980);
    private static final PointData CATALOG_SCROLL_TO = new PointData(360, 620);
    private static final int LINGERING_DIALOG_BACKS = 3;

    enum OpenResult {
        OPEN,
        FAILED
    }

    enum EnsureResult {
        ALREADY_ACTIVE,
        APPLIED,
        INVENTORY_EMPTY,
        VERIFY_FAILED,
        OPEN_FAILED
    }

    record EnsureOutcome(EnsureResult result, Duration remaining) {
    }

    CityShieldRoutineBase(AccountDescriptor profile, TpDailyTaskEnum type) {
        super(profile, type);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    OpenResult openWarsPanel() {
        dismissLingeringObtainMore();
        ImageSearchResultData entry = templateSearchHelper.locatePattern(
                TemplatesEnum.CITY_BONUS_ENTRY, SearchConfigConstants.DEFAULT_SINGLE);
        if (entry != null && entry.isFound()) {
            tapInside(entry);
        } else {
            tapInside(CommonGameAreas.CITY_BONUS_ENTRY);
        }
        sleepTask(OPEN_SETTLE_MS);

        if (!isCityBonusOpen()) {
            dismissLingeringObtainMore();
            tapInside(CommonGameAreas.CITY_BONUS_ENTRY);
            sleepTask(OPEN_SETTLE_MS);
        }
        if (!isCityBonusOpen()) {
            return OpenResult.FAILED;
        }

        ImageSearchResultData wars = templateSearchHelper.locatePattern(
                TemplatesEnum.CITY_BONUS_WARS_TAB, SearchConfigConstants.DEFAULT_SINGLE);
        if (wars == null || !wars.isFound()) {
            tapInside(CommonGameAreas.CITY_BONUS_WARS_TAB);
            sleepTask(500);
        }
        return OpenResult.OPEN;
    }

    boolean isCityBonusOpen() {
        ImageSearchResultData title = templateSearchHelper.locatePattern(
                TemplatesEnum.CITY_BONUS_TITLE,
                SearchConfig.builder()
                        .withCoordinates(
                                CommonGameAreas.CITY_BONUS_TITLE_AREA.origin(),
                                CommonGameAreas.CITY_BONUS_TITLE_AREA.extent())
                        .withThreshold(TITLE_THRESHOLD)
                        .withMaxAttempts(1)
                        .build());
        return title != null && title.isFound();
    }

    CityShieldWarsPanel.ActiveTimer readActiveTimer() {
        BufferedImage frame = captureFrame();
        CityShieldWarsPanel.ActiveTimer color = CityShieldWarsPanel.classifyActive(frame);
        if (color.presence() == CityShieldWarsPanel.Presence.IDLE) {
            return color;
        }
        String text = stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_TIMER_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_TIMER_OCR.bottomRight(),
                3,
                200L,
                CommonOCRSettings.CITY_SHIELD_TIMER_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        return CityShieldWarsPanel.withParsedTimer(color, text);
    }

    EnsureOutcome ensureShield(CityShieldDurationEnum duration, Duration minimumCover) {
        if (openWarsPanel() != OpenResult.OPEN) {
            return new EnsureOutcome(EnsureResult.OPEN_FAILED, null);
        }

        CityShieldWarsPanel.ActiveTimer current = readActiveTimer();
        if (current.isActive()) {
            publishStatus(current.remaining());
            if (CityShieldSchedule.alreadyCovered(current.remaining(), minimumCover, getProfile())) {
                return new EnsureOutcome(EnsureResult.ALREADY_ACTIVE, current.remaining());
            }
        }

        if (!openShieldCatalog()) {
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, current.remaining());
        }

        boolean preferFree = CityShieldSchedule.preferFree(getProfile());
        Optional<CityShieldWarsPanel.UseTarget> use = resolveCatalogUse(preferFree, duration);
        if (use.isEmpty()) {
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, null);
        }
        if (!use.get().enabled()) {
            return new EnsureOutcome(EnsureResult.INVENTORY_EMPTY, null);
        }

        logInfo("City shield applying "
                + (use.get().rechargeable()
                        ? "rechargeable Protection Shield"
                        : duration.label() + " consumable")
                + (CityShieldSchedule.isCritical(current.remaining(), getProfile())
                        ? " (critical remaining)" : ""));
        tapInside(use.get().tapArea());
        sleepTask(APPLY_SETTLE_MS);

        EnsureResult buyResult = resolvePostUseBuyFlow(!use.get().rechargeable(), duration);
        if (buyResult == EnsureResult.INVENTORY_EMPTY) {
            return new EnsureOutcome(EnsureResult.INVENTORY_EMPTY, null);
        }
        if (buyResult == EnsureResult.VERIFY_FAILED) {
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, null);
        }

        if (!isCityBonusOpen()) {
            pressBack();
            sleepTask(OPEN_SETTLE_MS);
        }
        if (openWarsPanel() != OpenResult.OPEN) {
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, null);
        }

        CityShieldWarsPanel.ActiveTimer after = readActiveTimer();
        if (!after.isActive()) {
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, null);
        }
        Duration storedRemaining = CityShieldService.getServices().remaining(getProfile().getId());
        publishStatus(after.remaining());
        if (current.isActive()
                && current.remaining() != null
                && after.remaining().compareTo(current.remaining().plusMinutes(2)) <= 0) {
            logWarning("City shield menu timer "
                    + after.remaining()
                    + " did not grow past stored remaining "
                    + storedRemaining
                    + " / prior menu "
                    + current.remaining());
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, after.remaining());
        }
        if (!use.get().rechargeable()
                && !CityShieldWarsPanel.remainingMatchesDuration(after.remaining(), duration)) {
            logWarning("City shield applied remaining "
                    + after.remaining()
                    + " does not match configured " + duration.label());
            return new EnsureOutcome(EnsureResult.VERIFY_FAILED, after.remaining());
        }
        logInfo("City shield menu timer "
                + after.remaining()
                + " grew past stored remaining "
                + storedRemaining);
        return new EnsureOutcome(EnsureResult.APPLIED, after.remaining());
    }

    private Optional<CityShieldWarsPanel.UseTarget> resolveCatalogUse(
            boolean preferFree, CityShieldDurationEnum duration) {
        BufferedImage catalog = captureFrame();
        if (preferFree) {
            Optional<CityShieldWarsPanel.UseTarget> free =
                    CityShieldWarsPanel.rechargeableTarget(catalog);
            if (free.isPresent() && free.get().enabled()) {
                return free;
            }
        }
        for (int attempt = 0; attempt < CATALOG_SCROLL_ATTEMPTS; attempt++) {
            if (attempt > 0) {
                swipe(CATALOG_SCROLL_FROM, CATALOG_SCROLL_TO, CATALOG_SCROLL_MS);
                sleepTask(OPEN_SETTLE_MS);
                catalog = captureFrame();
            }
            List<CityShieldWarsPanel.CatalogRow> rows = CityShieldWarsPanel.catalogRows(catalog);
            Optional<CityShieldWarsPanel.CatalogRow> match =
                    CityShieldWarsPanel.rowForDuration(catalog, rows, duration);
            if (match.isPresent()) {
                logInfo("City shield catalog matched " + duration.catalogTitle()
                        + " at row midY=" + match.get().midY());
                return CityShieldWarsPanel.paidTarget(duration, match.get(), catalog);
            }
            logInfo("City shield catalog missing " + duration.catalogTitle()
                    + "; visible paid rows=" + rows.size());
        }
        return Optional.empty();
    }

    /**
     * After Use: inventory apply may already be done; Owned: 0 opens Obtain more
     * then Purchase confirm. Returns APPLIED when no buy UI, INVENTORY_EMPTY when
     * gem buy is disabled, VERIFY_FAILED when buy UI is stuck.
     */
    EnsureResult resolvePostUseBuyFlow(boolean mayNeedGemPurchase, CityShieldDurationEnum duration) {
        BufferedImage frame = captureFrame();
        String title = readBuyDialogTitle();
        CityShieldWarsPanel.BuyDialog dialog = CityShieldWarsPanel.classifyBuyDialog(frame, title);

        if (dialog == CityShieldWarsPanel.BuyDialog.REPLACE_CONFIRM) {
            if (!confirmShieldReplace(frame)) {
                return EnsureResult.VERIFY_FAILED;
            }
            frame = captureFrame();
            title = readBuyDialogTitle();
            dialog = CityShieldWarsPanel.classifyBuyDialog(frame, title);
        }

        if (dialog == CityShieldWarsPanel.BuyDialog.NONE) {
            // Use from backpack (or rechargeable) — timer verification happens after return.
            return EnsureResult.APPLIED;
        }

        if (!mayNeedGemPurchase || !CityShieldSchedule.buyWithGems(getProfile())) {
            dismissBuyDialog();
            return EnsureResult.INVENTORY_EMPTY;
        }

        if (dialog == CityShieldWarsPanel.BuyDialog.OBTAIN_MORE) {
            Optional<CityShieldDurationEnum> offered =
                    CityShieldWarsPanel.durationFromObtainTitle(readObtainItemTitle());
            if (offered.isEmpty()) {
                offered = CityShieldWarsPanel.matchObtainDuration(frame);
            }
            if (mayNeedGemPurchase && offered.orElse(null) != duration) {
                logWarning("City shield Obtain more is "
                        + offered.map(CityShieldDurationEnum::catalogTitle).orElse("unreadable")
                        + ", not configured " + duration.catalogTitle());
                dismissBuyDialog();
                return EnsureResult.VERIFY_FAILED;
            }
            Optional<AreaData> buyAndUse = CityShieldWarsPanel.findGemSpendButton(
                    frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH);
            if (buyAndUse.isEmpty()) {
                return EnsureResult.VERIFY_FAILED;
            }
            logInfo("City shield: Owned 0 — tapping Buy & Use");
            tapInside(buyAndUse.get());
            sleepTask(BUY_SETTLE_MS);
            frame = captureFrame();
            title = readBuyDialogTitle();
            dialog = CityShieldWarsPanel.classifyBuyDialog(frame, title);
        }

        if (dialog == CityShieldWarsPanel.BuyDialog.PURCHASE_CONFIRM) {
            Optional<AreaData> confirm = CityShieldWarsPanel.findGemSpendButton(
                    frame, CommonGameAreas.CITY_SHIELD_BUY_DIALOG_SEARCH);
            if (confirm.isEmpty()) {
                return EnsureResult.VERIFY_FAILED;
            }
            logInfo("City shield: confirming gem Purchase");
            tapInside(confirm.get());
            sleepTask(BUY_SETTLE_MS);
            return EnsureResult.APPLIED;
        }

        if (dialog == CityShieldWarsPanel.BuyDialog.NONE) {
            // Some clients skip the daily Purchase confirm ("Don't show this again").
            return EnsureResult.APPLIED;
        }

        return EnsureResult.VERIFY_FAILED;
    }

    private boolean confirmShieldReplace(BufferedImage frame) {
        Duration storedRemaining = CityShieldService.getServices().remaining(getProfile().getId());
        String remainingText = stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_REPLACE_TIMER_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_REPLACE_TIMER_OCR.bottomRight(),
                2,
                150L,
                CommonOCRSettings.CITY_SHIELD_TIMER_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        Duration dialogRemaining = CityShieldWarsPanel.parseTimer(remainingText);
        if (dialogRemaining != null) {
            logInfo("City shield replace Confirmation remaining "
                    + dialogRemaining
                    + "; stored remaining "
                    + storedRemaining);
        }
        Optional<AreaData> confirm = CityShieldWarsPanel.findReplaceConfirmButton(frame);
        if (confirm.isEmpty()) {
            logWarning("City shield replace Confirmation did not show the blue Confirm control");
            return false;
        }
        logInfo("City shield: confirming inventory replace");
        tapInside(confirm.get());
        sleepTask(BUY_SETTLE_MS);
        return true;
    }

    private String readObtainItemTitle() {
        return stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_OBTAIN_ITEM_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_OBTAIN_ITEM_OCR.bottomRight(),
                2,
                150L,
                CommonOCRSettings.CITY_SHIELD_OBTAIN_ITEM_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
    }

    private String readBuyDialogTitle() {
        String header = stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR.bottomRight(),
                2,
                150L,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        String obtain = stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_OBTAIN_TITLE_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_OBTAIN_TITLE_OCR.bottomRight(),
                2,
                150L,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        String purchase = stringHelper.attemptRecognition(
                CommonGameAreas.CITY_SHIELD_PURCHASE_TITLE_OCR.topLeft(),
                CommonGameAreas.CITY_SHIELD_PURCHASE_TITLE_OCR.bottomRight(),
                2,
                150L,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        String replaceBody = stringHelper.attemptRecognition(
                CommonGameAreas.CONFIRMATION_DIALOG_BODY.topLeft(),
                CommonGameAreas.CONFIRMATION_DIALOG_BODY.bottomRight(),
                1,
                100L,
                CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS,
                s -> s != null && !s.isBlank(),
                String::trim);
        StringBuilder combined = new StringBuilder();
        if (header != null) {
            combined.append(header).append(' ');
        }
        if (obtain != null) {
            combined.append(obtain).append(' ');
        }
        if (purchase != null) {
            combined.append(purchase).append(' ');
        }
        if (replaceBody != null) {
            combined.append(replaceBody);
        }
        return combined.toString().trim();
    }

    private void dismissLingeringObtainMore() {
        for (int attempt = 0; attempt < LINGERING_DIALOG_BACKS; attempt++) {
            String header = stringHelper.attemptRecognition(
                    CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR.topLeft(),
                    CommonGameAreas.CITY_SHIELD_DIALOG_TITLE_OCR.bottomRight(),
                    1,
                    100L,
                    CommonOCRSettings.CITY_SHIELD_DIALOG_TITLE_SETTINGS,
                    s -> s != null && !s.isBlank(),
                    String::trim);
            if (!CityShieldWarsPanel.mentionsObtainMore(header)) {
                return;
            }
            logInfo("City shield dismissing leftover Obtain more before City Bonus");
            pressBack();
            sleepTask(OPEN_SETTLE_MS);
        }
    }

    private void dismissBuyDialog() {
        pressBack();
        sleepTask(400);
        pressBack();
        sleepTask(400);
    }

    boolean openShieldCatalog() {
        ImageSearchResultData icon = templateSearchHelper.locatePattern(
                TemplatesEnum.CITY_SHIELD_ROW_ICON, SearchConfigConstants.DEFAULT_SINGLE);
        if (icon != null && icon.isFound()) {
            tapInside(icon);
        } else {
            tapNear(CityShieldWarsPanel.shieldRowTap());
        }
        sleepTask(OPEN_SETTLE_MS);

        ImageSearchResultData use = templateSearchHelper.locatePattern(
                TemplatesEnum.CITY_SHIELD_USE_BUTTON, SearchConfigConstants.DEFAULT_SINGLE);
        return use != null && use.isFound();
    }

    void closePanel() {
        for (int i = 0; i < 3 && isCityBonusOpen(); i++) {
            pressBack();
            sleepTask(400);
        }
    }

    void publishStatus(Duration remaining) {
        Long id = getProfile().getId();
        if (remaining == null || remaining.isZero() || remaining.isNegative()) {
            CityShieldService.getServices().clear(id);
        } else {
            CityShieldService.getServices().recordActive(id, remaining);
        }
    }

    String captureFailure(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "cityshield", type, profile);
    }

    LocalDateTime rescheduleFromRemaining(LocalDateTime now, Duration remaining) {
        return CityShieldSchedule.maintainNextCheck(now, remaining, getProfile());
    }

    private BufferedImage captureFrame() {
        RawImageData raw = emuManager.captureScreen(EMULATOR_NUMBER);
        if (raw == null) {
            return null;
        }
        return ImageConverter.toBufferedImage(raw);
    }
}
