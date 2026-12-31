package dev.frostguard.engine.helper;

import dev.frostguard.api.configs.TpMessageSeverityEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.input.TapJitterPolicy;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.schedule.StaminaWaitScheduler;
import dev.frostguard.engine.service.LoggingService;
import dev.frostguard.engine.service.StaminaService;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.convert.RegexNumberParser;
import dev.frostguard.vision.logging.ProfileContextLogger;
import dev.frostguard.vision.ocr.ResilientOcrExecutor;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.regex.Pattern;

// Orchestrates stamina tracking: OCR reads, regen delay computation,
// availability gating, item top-ups, and travel time parsing.
public class StaminaHelper {

    private static final int STAMINA_DIALOG_SETTLE_MS = 1000;
    private static final int STAMINA_DIALOG_RETRY_BACK_MS = 350;
    private static final int STAMINA_OCR_ATTEMPTS = 5;
    private static final long STAMINA_OCR_RETRY_MS = 200L;
    private static final int STAMINA_DIALOG_OPEN_ATTEMPTS = 2;
    private static final int STAMINA_HUD_RETAPS = 3;
    private static final int STAMINA_HUD_RETAP_WAIT_MS = 1500;
    private static final long MAP_FRAME_REUSE_MS = 5_000L;
    private static final int WELCOME_BACK_DISMISS_MS = 1000;
    private static final Pattern HUD_STAMINA_FRACTION =
            Pattern.compile("([0-9]+|[1-9][0-9]{0,2}(?:,[0-9]{3})+)\\s*/\\s*[1-9][0-9]*");
    // OCR can read an over-cap thousands separator as a slash, e.g. 3/723/200.
    private static final Pattern HUD_STAMINA_MISREAD_GROUPING =
            Pattern.compile("([1-9][0-9]{0,2}(?:/[0-9]{3})+)\\s*/\\s*200");

    private final EmulatorController device;
    private final String deviceSlot;
    private final TapInteractionService taps;
    private final ResilientOcrExecutor<Integer> numberReader;
    private final StaminaService persistence;
    private final Long accountKey;
    private final ProfileContextLogger trace;
    private final MarchHelper marchSupport;
    private final String accountLabel;
    private final LoggingService centralLog;
    private final StaminaItemTopUpFlow itemTopUpFlow;
    private final HudStaminaUi hudStaminaUi;

    interface HudStaminaUi {
        void openStaminaDialog(int settleMs) throws Exception;

        /** True when Obtain more shows the stamina fraction row. */
        boolean isStaminaDialogOpen() throws Exception;

        Integer readStamina(int attempts, long retryMs) throws Exception;

        /**
         * Confirms a Welcome back dialog covering the HUD; true when one was dismissed.
         * {@code reuseFrame} inspects the frame just captured by {@link #isStaminaDialogOpen()}.
         */
        default boolean dismissWelcomeBack(boolean reuseFrame) {
            return false;
        }

        /** True when the last captured frame is an uncovered City or World screen. */
        default boolean onUncoveredMap() {
            return false;
        }

        void cleanup() throws Exception;
    }

    /**
     * Parses HUD Obtain-more stamina, including over-cap thousands grouping
     * and the OCR misread where the comma becomes a slash ({@code 3/723/200}).
     * Adapted from Shederator/wosbot#448.
     */
    static Integer parseHudStamina(String text) {
        if (text == null) {
            return null;
        }
        String value = text.strip();
        var fraction = HUD_STAMINA_FRACTION.matcher(value);
        if (!fraction.matches()) {
            fraction = HUD_STAMINA_MISREAD_GROUPING.matcher(value);
            if (!fraction.matches()) {
                return null;
            }
        }
        try {
            return Integer.parseInt(fraction.group(1).replace(",", "").replace("/", ""));
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    /** Keeps a parseable fraction; otherwise tries reading each side of the slash separately. */
    static String withSplitFallback(String text, RawImageData frame) {
        if (parseHudStamina(text) != null) {
            return text;
        }
        Integer split = StaminaFractionSplit.read(frame);
        return split == null ? text : split + "/200";
    }

    public StaminaHelper(EmulatorController emuManager, String emulatorNumber,
                         ResilientOcrExecutor<Integer> integerHelper,
                         AccountDescriptor profile, MarchHelper marchHelper) {
        this.device = emuManager;
        this.deviceSlot = emulatorNumber;
        this.taps = TapInteractionService.forController(emuManager, emulatorNumber);
        this.numberReader = integerHelper;
        this.persistence = StaminaService.getServices();
        this.accountKey = profile.getId();
        this.trace = new ProfileContextLogger(StaminaHelper.class, profile);
        this.marchSupport = marchHelper;
        this.accountLabel = profile.getName();
        this.centralLog = LoggingService.obtain();
        this.itemTopUpFlow = new StaminaItemTopUpFlow(observed -> {
            int tracked = persistence.getCurrentStamina(accountKey);
            persistence.setStamina(accountKey, observed);
            emitInfo("Obtain-more dialog: synchronized tracked stamina " + tracked + " -> " + observed);
        });
        this.hudStaminaUi = new HudStaminaUi() {
            @Override
            public void openStaminaDialog(int settleMs) {
                taps.tapInside(CommonGameAreas.HUD_STAMINA_ENTRY, 1, settleMs);
            }

            @Override
            public boolean isStaminaDialogOpen() {
                RawImageData frame = device.captureScreen(deviceSlot);
                return StaminaDialogPresence.looksOpen(ImageConverter.toBufferedImage(frame));
            }

            @Override
            public Integer readStamina(int attempts, long retryMs) {
                // Reuse the dialog-open capture on the first OCR try; refresh only
                // after a settle pause between retries.
                final boolean[] refreshBeforeRead = {
                        device.peekLastFrame(deviceSlot) == null
                };
                ResilientOcrExecutor.TextExtractor extractor = (config, topLeft, bottomRight) -> {
                    if (refreshBeforeRead[0]) {
                        device.captureScreen(deviceSlot);
                    }
                    refreshBeforeRead[0] = retryMs > 0L;
                    String text = device.readText(deviceSlot, topLeft, bottomRight, config, true);
                    String recovered = withSplitFallback(text, device.peekLastFrame(deviceSlot));
                    if (recovered != null && !recovered.equals(text)) {
                        emitDebug("Stamina fraction '" + text + "' recovered by split read as " + recovered);
                    }
                    return recovered;
                };
                return new ResilientOcrExecutor<Integer>(extractor).attemptRecognition(
                        CommonGameAreas.STAMINA_OCR_AREA.topLeft(),
                        CommonGameAreas.STAMINA_OCR_AREA.bottomRight(),
                        attempts, retryMs,
                        CommonOCRSettings.HUD_STAMINA_FRACTION_SETTINGS,
                        text -> parseHudStamina(text) != null,
                        StaminaHelper::parseHudStamina);
            }

            @Override
            public boolean dismissWelcomeBack(boolean reuseFrame) {
                RawImageData frame = reuseFrame ? device.peekLastFrame(deviceSlot) : null;
                if (frame == null) {
                    frame = device.captureScreen(deviceSlot);
                }
                WelcomeBackDialog.Evidence evidence = WelcomeBackDialog.inspect(frame);
                if (!evidence.detected() || !taps.tapInside(evidence.confirm())) {
                    return false;
                }
                pause(WELCOME_BACK_DISMISS_MS);
                WelcomeBackDialog.Evidence after = WelcomeBackDialog.inspect(device.captureScreen(deviceSlot));
                if (after.detected() && taps.tapInside(after.confirm())) {
                    pause(WELCOME_BACK_DISMISS_MS);
                }
                return true;
            }

            @Override
            public boolean onUncoveredMap() {
                return StaminaDialogPresence.onUncoveredMap(
                        device.captureScreenOrReuse(deviceSlot, MAP_FRAME_REUSE_MS));
            }

            @Override
            public void cleanup() {
                device.pressBack(deviceSlot);
            }
        };
    }

    StaminaHelper(StaminaService persistence, Long accountKey, HudStaminaUi hudStaminaUi) {
        this.device = null;
        this.deviceSlot = null;
        this.taps = null;
        this.numberReader = null;
        this.persistence = persistence;
        this.accountKey = accountKey;
        this.trace = null;
        this.marchSupport = null;
        this.accountLabel = "test";
        this.centralLog = null;
        this.itemTopUpFlow = null;
        this.hudStaminaUi = hudStaminaUi;
    }

    // Reads the stable City/World HUD entry via bounded OCR retries, persists, then closes its dialog.
    public void updateStaminaFromHud() {
        emitDebug("Opening HUD stamina dialog");
        long startMs = System.currentTimeMillis();

        boolean leaveOnMap = false;
        try {
            // Overnight stamina misses were Myriad Bazaar / other full-screen shops where the
            // HUD can is not visible. Dismiss those before tapping stamina.
            dismissBlockingOverlayBeforeHudRead();
            if (hudStaminaUi.dismissWelcomeBack(false)) {
                emitInfo("Dismissed Welcome back before the stamina HUD read");
            }

            ensureStaminaDialogOpen();
            if (hudStaminaUi.onUncoveredMap()) {
                leaveOnMap = true;
                String snapshot = retainStaminaOcrFailureSnapshot();
                emitWarn("Stamina dialog did not open after the HUD taps (elapsed "
                        + (System.currentTimeMillis() - startMs) + "ms); " + snapshot);
                return;
            }

            Integer reading = hudStaminaUi.readStamina(STAMINA_OCR_ATTEMPTS, STAMINA_OCR_RETRY_MS);
            if (reading == null && hudStaminaUi.dismissWelcomeBack(true)) {
                emitInfo("Dismissed Welcome back that appeared during the stamina read; reopening the stamina dialog");
                if (!hudStaminaUi.isStaminaDialogOpen()) {
                    ensureStaminaDialogOpen();
                }
                reading = hudStaminaUi.onUncoveredMap()
                        ? null
                        : hudStaminaUi.readStamina(STAMINA_OCR_ATTEMPTS, STAMINA_OCR_RETRY_MS);
            } else if (reading == null && hudStaminaUi.onUncoveredMap()) {
                // A reward or transition after Welcome back can look like the fraction row.
                emitInfo("Stamina dialog closed during the read; reopening it");
                if (retapIgnoredHud()) {
                    reading = hudStaminaUi.readStamina(STAMINA_OCR_ATTEMPTS, STAMINA_OCR_RETRY_MS);
                }
            }

            if (reading == null) {
                leaveOnMap = hudStaminaUi.onUncoveredMap();
                String header = readHudHeaderText();
                String snapshot = retainStaminaOcrFailureSnapshot();
                emitWarn("Stamina OCR failed after " + STAMINA_OCR_ATTEMPTS + " attempts (elapsed "
                        + (System.currentTimeMillis() - startMs) + "ms); headerOcr='" + header
                        + "'; " + snapshot);
            } else {
                emitInfo("Stamina read: " + reading);
                persistence.setStamina(accountKey, reading);
            }
        } catch (Exception ex) {
            emitWarn("Stamina update error: " + ex.getMessage());
        } finally {
            // Safety navigation back
            if (!leaveOnMap) {
                try {
                    hudStaminaUi.cleanup();
                } catch (Exception ex) {
                    emitDebug("Press-back cleanup error: " + ex.getMessage());
                }
            }
        }
    }

    private void dismissBlockingOverlayBeforeHudRead() {
        if (device == null || deviceSlot == null) {
            return;
        }
        for (int attempt = 0; attempt < 3; attempt++) {
            String header = readHudHeaderText();
            if (!isBlockingHudOverlay(header)) {
                return;
            }
            emitWarn("Dismissing overlay before stamina HUD read; headerOcr='" + header + "'");
            device.pressBack(deviceSlot);
            try {
                Thread.sleep(700);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    private String readHudHeaderText() {
        if (device == null || deviceSlot == null) {
            return "";
        }
        try {
            String text = device.readText(deviceSlot,
                    new PointData(70, 0), new PointData(560, 90), null, true);
            return text == null ? "" : text.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    static boolean isBlockingHudOverlay(String headerText) {
        if (headerText == null || headerText.isBlank()) {
            return false;
        }
        String normalized = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return normalized.contains("myriadbazaar")
                || normalized.contains("topup")
                || normalized.contains("topupcenter")
                || normalized.contains("deals")
                || normalized.contains("events")
                || normalized.contains("chieforder")
                || normalized.contains("alliancewar")
                || normalized.contains("backpack");
    }

    /**
     * Tapping the HUD can open a buff tooltip or miss the can. Confirm Obtain more
     * is open; otherwise retap, pressing Back first only when something covers the map.
     */
    void ensureStaminaDialogOpen() throws Exception {
        boolean welcomeBackHandled = false;
        for (int attempt = 1; attempt <= STAMINA_DIALOG_OPEN_ATTEMPTS; attempt++) {
            hudStaminaUi.openStaminaDialog(STAMINA_DIALOG_SETTLE_MS);
            boolean open = hudStaminaUi.isStaminaDialogOpen();
            // Welcome back can pop in after the HUD tap, and its title looks like the fraction row.
            if (!welcomeBackHandled && hudStaminaUi.dismissWelcomeBack(true)) {
                welcomeBackHandled = true;
                emitInfo("Dismissed a late Welcome back dialog; reopening the stamina dialog");
                open = hudStaminaUi.isStaminaDialogOpen();
                if (!open) {
                    hudStaminaUi.openStaminaDialog(STAMINA_DIALOG_SETTLE_MS);
                    open = hudStaminaUi.isStaminaDialogOpen();
                }
            }
            if (!open && hudStaminaUi.onUncoveredMap()) {
                open = retapIgnoredHud();
                if (!open && hudStaminaUi.onUncoveredMap()) {
                    emitDebug("Stamina Obtain more still closed after " + STAMINA_HUD_RETAPS + " HUD retaps");
                    return;
                }
            }
            if (open) {
                if (attempt > 1) {
                    emitDebug("Stamina Obtain more opened after Back + retap");
                }
                return;
            }
            if (attempt >= STAMINA_DIALOG_OPEN_ATTEMPTS) {
                emitDebug("Stamina Obtain more still closed after " + attempt
                        + " open attempts; OCR will run on the current screen");
                return;
            }
            emitDebug("Stamina dialog not open after HUD tap (buff popup or miss). Back + retap.");
            hudStaminaUi.cleanup();
            pause(STAMINA_DIALOG_RETRY_BACK_MS);
        }
    }

    /**
     * Just after a character switch the game can ignore the HUD tap and stay on
     * the map. Wait for a late dialog, then tap again without Back.
     */
    private boolean retapIgnoredHud() throws Exception {
        for (int retap = 1; retap <= STAMINA_HUD_RETAPS; retap++) {
            pause(STAMINA_HUD_RETAP_WAIT_MS);
            boolean open = hudStaminaUi.isStaminaDialogOpen();
            if (hudStaminaUi.dismissWelcomeBack(true)) {
                emitInfo("Dismissed a late Welcome back dialog; reopening the stamina dialog");
                open = hudStaminaUi.isStaminaDialogOpen();
            }
            if (open) {
                return true;
            }
            if (!hudStaminaUi.onUncoveredMap()) {
                return false;
            }
            emitDebug("Stamina HUD tap was ignored; retapping (" + retap + "/" + STAMINA_HUD_RETAPS + ")");
            hudStaminaUi.openStaminaDialog(STAMINA_DIALOG_SETTLE_MS);
            open = hudStaminaUi.isStaminaDialogOpen();
            if (hudStaminaUi.dismissWelcomeBack(true)) {
                emitInfo("Dismissed a late Welcome back dialog; reopening the stamina dialog");
                open = hudStaminaUi.isStaminaDialogOpen();
            }
            if (open) {
                emitInfo("Stamina Obtain more opened after HUD retap " + retap);
                return true;
            }
            if (!hudStaminaUi.onUncoveredMap()) {
                return false;
            }
        }
        return false;
    }

    /**
     * Uses Chief Stamina items until the HUD holds at least {@code targetStamina}, opening the
     * Obtain-more dialog from the City or World HUD. The structured result distinguishes a
     * confirmed item shortage from transient OCR or UI failures so callers can schedule safely.
     *
     * @param itemReserve number of items never to spend
     */
    public StaminaTopUpResult topUpFromHud(int targetStamina, int itemReserve) {
        try {
            ensureStaminaDialogOpen();
            if (hudStaminaUi.onUncoveredMap()) {
                emitWarn("Stamina dialog did not open for the top-up");
                return StaminaTopUpResult.uiNotFound();
            }
        } catch (Exception ex) {
            emitWarn("Stamina top-up open error: " + ex.getMessage());
        }

        StaminaTopUpResult result = useItemsInOpenDialog(targetStamina, itemReserve);
        device.pressBack(deviceSlot);
        pause(500);
        return result;
    }

    RawImageData captureStaminaDiagnosticFrame() {
        RawImageData existing = device.peekLastFrame(deviceSlot);
        return existing != null ? existing : device.captureScreen(deviceSlot);
    }

    DiagnosticSnapshotStore diagnosticSnapshotStore() {
        return DiagnosticSnapshotStore.forCurrentWorkspace();
    }

    boolean diagnosticSnapshotsEnabled() {
        return diagnosticSnapshotStore().isEnabled();
    }

    String retainStaminaOcrFailureSnapshot() {
        if (!diagnosticSnapshotsEnabled()) {
            return "snapshot=disabled";
        }
        try {
            RawImageData frame = captureStaminaDiagnosticFrame();
            try {
                ImageConverter.toBufferedImage(frame);
            } catch (RuntimeException failure) {
                return "snapshot=unavailable; reason=capture-returned-no-valid-frame";
            }
            return diagnosticSnapshotStore().write(frame, "stamina",
                            DiagnosticSnapshotStore.profileToken(accountLabel, accountKey),
                            "ocr-failed", Instant.now())
                    .map(path -> "snapshot=" + path)
                    .orElse("snapshot=unavailable; reason=write-failed");
        } catch (RuntimeException failure) {
            return "snapshot=unavailable; reason=" + failure.getClass().getSimpleName();
        }
    }

    /** Same, but for the dialog the game opens itself when a red deploy cost is pressed. */
    public StaminaTopUpResult refillFromOpenDialog(int targetStamina, int itemReserve) {
        StaminaTopUpResult result = useItemsInOpenDialog(targetStamina, itemReserve);
        emitInfo("Closing obtain-more dialog");
        taps.tapNear(CommonGameAreas.STAMINA_DIALOG_CLOSE, TapJitterPolicy.DEFAULT_POINT_JITTER_RADIUS);
        pause(800);
        return result;
    }

    private StaminaTopUpResult useItemsInOpenDialog(int targetStamina, int itemReserve) {
        var useButton = device.locatePattern(deviceSlot, dev.frostguard.api.configs.TemplatesEnum.STAMINA_ITEM_USE_BUTTON,
                CommonGameAreas.STAMINA_DIALOG_USE_BUTTON.topLeft(),
                CommonGameAreas.STAMINA_DIALOG_USE_BUTTON.bottomRight(), 85);
        if (!useButton.isFound()) {
            emitWarn("Chief Stamina Use button not found in the obtain-more dialog");
            return StaminaTopUpResult.uiNotFound();
        }

        StaminaTopUpResult result = itemTopUpFlow.topUp(new StaminaItemTopUpFlow.Dialog() {
            @Override
            public Integer readCurrentStamina() {
                return readDialogNumber(CommonGameAreas.STAMINA_DIALOG_CURRENT,
                        CommonOCRSettings.STAMINA_FRACTION_SETTINGS, "current stamina");
            }

            @Override
            public Integer readItemCount() {
                return readDialogNumber(CommonGameAreas.STAMINA_DIALOG_ITEM_COUNT,
                        CommonOCRSettings.SPENT_STAMINA_SETTINGS, "chief stamina item count");
            }

            @Override
            public boolean useItem() {
                var currentUseButton = device.locatePattern(
                        deviceSlot,
                        dev.frostguard.api.configs.TemplatesEnum.STAMINA_ITEM_USE_BUTTON,
                        CommonGameAreas.STAMINA_DIALOG_USE_BUTTON.topLeft(),
                        CommonGameAreas.STAMINA_DIALOG_USE_BUTTON.bottomRight(),
                        85);
                if (!currentUseButton.isFound()) {
                    emitWarn("Chief Stamina Use button disappeared during top-up");
                    return false;
                }
                taps.tapInside(currentUseButton);
                pause(600);
                return true;
            }
        }, targetStamina, itemReserve);
        logTopUpResult(result, targetStamina, itemReserve);
        return result;
    }

    private void logTopUpResult(StaminaTopUpResult result, int targetStamina, int itemReserve) {
        String evidence = "status=" + result.status()
                + " observed=" + result.observedStamina()
                + " target=" + targetStamina
                + " itemCount=" + result.itemCount()
                + " reserve=" + itemReserve
                + " needed=" + result.itemsNeeded()
                + " final=" + result.finalStamina();
        if (result.successful()) {
            emitInfo("Stamina top-up result: " + evidence);
        } else {
            emitWarn("Stamina top-up result: " + evidence);
        }
    }

    private Integer readDialogNumber(dev.frostguard.api.domain.AreaData area,
                                     dev.frostguard.api.domain.OcrSettingsData settings, String label) {
        Integer value = numberReader.attemptRecognition(area.topLeft(), area.bottomRight(), 3, 100L, settings,
                txt -> RegexNumberParser.conformsTo(txt, CommonOCRSettings.NUMBER_PATTERN),
                txt -> RegexNumberParser.extractByPattern(txt, CommonOCRSettings.NUMBER_PATTERN));
        emitInfo("Obtain-more dialog: " + label + " = " + (value == null ? "unreadable" : value));
        return value;
    }

    void pause(long ms) {
        try { Thread.sleep(ms); }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    public void subtractStamina(Integer spent, boolean rally) {
        int deduction;
        if (spent != null) {
            deduction = spent;
        } else {
            deduction = rally ? 25 : 10;
        }
        emitDebug("Deducting " + deduction + " (current " + persistence.getCurrentStamina(accountKey) + ")");
        persistence.subtractStamina(accountKey, deduction);
    }

    public void addStamina(Integer amount) {
        if (amount == null) return;
        emitDebug("Crediting " + amount + " (current " + persistence.getCurrentStamina(accountKey) + ")");
        persistence.addStamina(accountKey, amount);
    }

    public int getCurrentStamina() {
        return persistence.getCurrentStamina(accountKey);
    }

    // Computes minutes needed for stamina to regenerate from current to target.
    public int staminaRegenerationTime(int current, int target) {
        int waitMinutes = Math.toIntExact(StaminaService.minutesToRegenerate(current, target));
        if (waitMinutes > 0) {
            emitDebug((target - current) + " points deficit → " + waitMinutes + " min wait");
        }
        return waitMinutes;
    }

    // Validates stamina and optionally march slots; reschedules on failure.
    // If verifyMarches is true, also checks march availability.
    public boolean checkStaminaAndMarchesOrReschedule(
            int min, int refresh, StaminaWaitScheduler scheduler) {
        return verifyReadiness(min, refresh, scheduler, true);
    }

    public boolean checkStaminaOrReschedule(
            int min, int refresh, StaminaWaitScheduler scheduler) {
        return verifyReadiness(min, refresh, scheduler, false);
    }

    private boolean verifyReadiness(int min, int refresh,
                                    StaminaWaitScheduler scheduler, boolean verifyMarches) {
        int level = persistence.getCurrentStamina(accountKey);
        emitInfo("Stamina check: " + level);

        if (level < min) {
            int regenMinutes = staminaRegenerationTime(level, refresh);
            LocalDateTime retry = LocalDateTime.now().plusMinutes(regenMinutes);
            scheduler.deferForStamina(min, refresh, retry);
            emitInfo("Insufficient (" + level + "/" + min + ") - retry " +
                    GameTimeUtils.formatCountdown(retry));
            return false;
        }

        if (verifyMarches) {
            LocalDateTime now = LocalDateTime.now();
            Optional<LocalDateTime> freeAt = marchSupport.nextFreeSlotAt(now);
            if (freeAt.isEmpty() || freeAt.get().isAfter(now.plusSeconds(2))) {
                LocalDateTime retry = freeAt.orElse(now.plusMinutes(5));
                scheduler.reschedule(retry);
                emitInfo("No march queue is free. Next check at " + GameTimeUtils.formatCountdown(retry) + ".");
                return false;
            }
        }

        return true;
    }

    // ── logging shortcuts ────────────────────────────────────────────

    private void emitInfo(String msg) {
        String full = accountLabel + " - " + msg;
        if (trace != null) trace.info(full);
        if (centralLog != null) centralLog.emit(TpMessageSeverityEnum.INFO, "StaminaHelper", accountLabel, msg);
    }

    private void emitWarn(String msg) {
        String full = accountLabel + " - " + msg;
        if (trace != null) trace.warn(full);
        if (centralLog != null) centralLog.emit(TpMessageSeverityEnum.WARNING, "StaminaHelper", accountLabel, msg);
    }

    private void emitDebug(String msg) {
        String full = accountLabel + " - " + msg;
        if (trace != null) trace.debug(full);
        if (centralLog != null) centralLog.emit(TpMessageSeverityEnum.DEBUG, "StaminaHelper", accountLabel, msg);
    }
}
