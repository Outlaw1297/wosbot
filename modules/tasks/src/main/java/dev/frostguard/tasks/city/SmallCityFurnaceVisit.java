package dev.frostguard.tasks.city;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Locale;
import java.util.function.BiFunction;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.nav.LeftMenuTextSettings;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrException;

/** Drives {@link SmallCityFurnaceFlow} on the emulator with the shared building-upgrade steps. */
final class SmallCityFurnaceVisit extends UpgradeBuildingsRoutine implements SmallCityFurnaceFlow.Ui {

    private static final int PAGE_CHECKS = 6;
    private static final int PAGE_POLL_MS = 700;
    private static final int TAP_RADIUS = 8;
    private static final int MAX_BACK_STEPS = 4;

    private RawImageData lastFrame;

    SmallCityFurnaceVisit(AccountDescriptor profile, TpDailyTaskEnum task) {
        super(profile, task);
    }

    /** Runs one visit from the city view and returns the time of the next one. */
    LocalDateTime upgrade() {
        SmallCityFurnaceFlow.Result result = SmallCityFurnaceFlow.run(this);
        LocalDateTime next = result.nextVisit(LocalDateTime.now());
        if (result.outcome().isUnknown()) {
            logWarning(line("Expected the furnace, its requirements, or the city after Upgrade; observed "
                    + result.outcome() + ". Next check at " + next.format(DATETIME_FORMATTER) + "; "
                    + TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "cityupgrade",
                            "small-city-" + result.outcome().name().toLowerCase(Locale.ROOT).replace('_', '-'),
                            lastFrame, profile)));
        } else {
            logInfo(line(result.outcome()
                    + (result.outcome() == SmallCityFurnaceFlow.Outcome.STARTED && result.duration() == null
                            ? " (duration not read, fallback time)" : "")
                    + ". Next check at " + next.format(DATETIME_FORMATTER)));
        }
        return next;
    }

    void returnToCity() {
        for (int step = 0; step < MAX_BACK_STEPS && !homeOn(capture()); step++) {
            pressBack();
            sleepTask(900);
        }
    }

    @Override
    public boolean openFurnaceRequirements() {
        if (!openPanelFromStorm() && !openPanelInCityCentre()) {
            return false;
        }
        tapNear(SmallCityUpgradePage.HEADER_UPGRADE, TAP_RADIUS);
        sleepTask(1500);
        return true;
    }

    private boolean openPanelFromStorm() {
        capture();
        if (!SmallCityStormPage.bannerVisible(ocr())) {
            return false;
        }
        tapNear(SmallCityStormPage.BANNER, TAP_RADIUS);
        sleepTask(2000);
        PointData go = SmallCityStormPage.furnaceGo(matcherOn(capture()), ocr());
        if (go == null) {
            logInfo(line("This storm does not ask for the furnace."));
            returnToCity();
            return false;
        }
        logInfo(line("Opening the furnace from the storm page."));
        tapNear(go, TAP_RADIUS);
        sleepTask(2500);
        return awaitFurnacePanel();
    }

    private boolean openPanelInCityCentre() {
        logInfo(line("Selecting the furnace in the middle of the city."));
        returnToCity();
        tapNear(PrioritiseFurnaceRoutine.FURNACE_CENTER, TAP_RADIUS);
        sleepTask(1500);
        return awaitFurnacePanel();
    }

    private boolean awaitFurnacePanel() {
        for (int check = 0; check < PAGE_CHECKS; check++) {
            RawImageData frame = capture();
            if (SmallCityUpgradePage.isFurnacePanel(matcherOn(frame), image(frame))) {
                return true;
            }
            sleepTask(PAGE_POLL_MS);
        }
        return false;
    }

    /** The tutorial hand can cover the Upgrade label on single frames, so the page is polled. */
    @Override
    public SmallCityUpgradePage readPage() {
        for (int check = 0; check < PAGE_CHECKS; check++) {
            RawImageData frame = capture();
            SmallCityUpgradePage page = SmallCityUpgradePage.read(matcherOn(frame), image(frame));
            if (page != null) {
                logInfo(line("Requirements: " + (page.go() != null ? "another building first"
                        : page.obtain() != null ? "resources missing" : page.enabled() ? "met" : "unknown")));
                return page;
            }
            sleepTask(PAGE_POLL_MS);
        }
        return null;
    }

    @Override
    public SmallCityFurnaceFlow.Building openRequiredBuilding(PointData go) {
        tapNear(go, TAP_RADIUS);
        sleepTask(2500);
        for (int check = 0; check < PAGE_CHECKS; check++) {
            RawImageData frame = capture();
            CityUpgradeAction.Decision action = CityUpgradeAction.inspect(matcherOn(frame), image(frame));
            if (action.busy()) {
                logInfo(line("The required building is busy; Finish and Speedup were not tapped."));
                return SmallCityFurnaceFlow.Building.BUSY;
            }
            if (action.upgrade() != null && homeOn(frame)) {
                tapNear(action.upgrade(), TAP_RADIUS);
                sleepTask(1500);
                return SmallCityFurnaceFlow.Building.PAGE_OPENED;
            }
            sleepTask(PAGE_POLL_MS);
        }
        return SmallCityFurnaceFlow.Building.NOT_RECOGNIZED;
    }

    @Override
    public RepeatedResourceReplenishmentFlow.Result replenish() {
        RepeatedResourceReplenishmentFlow.Result result = replenishMissingResources();
        logInfo(line("Resource refill from owned items: " + result.outcome()
                + ", refilled=" + result.replenishedResources()));
        return result;
    }

    @Override
    public Duration readDuration(SmallCityUpgradePage page) {
        return readDuration(page, ocr());
    }

    static Duration readDuration(SmallCityUpgradePage page, BiFunction<AreaData, OcrSettingsData, String> ocr) {
        return BuildingQueueTimer.parse(ocr.apply(page.timer(), LeftMenuTextSettings.WHITE_DAY_DURATION));
    }

    @Override
    public boolean start(SmallCityUpgradePage page) {
        logInfo(line("Tapping the blue Upgrade button."));
        tapNear(page.upgrade(), TAP_RADIUS);
        for (int check = 0; check < PAGE_CHECKS; check++) {
            sleepTask(PAGE_POLL_MS);
            if (homeOn(capture())) {
                tapAllianceHelp();
                return true;
            }
        }
        return false;
    }

    private RawImageData capture() {
        checkPreemption();
        lastFrame = emuManager.captureScreen(EMULATOR_NUMBER);
        return lastFrame;
    }

    private boolean homeOn(RawImageData frame) {
        ImageSearchResultData home = emuManager.locatePattern(EMULATOR_NUMBER, frame,
                TemplatesEnum.GAME_HOME_FURNACE, SearchConfigConstants.DEFAULT_SINGLE.getThreshold());
        return home.isFound();
    }

    private BiFunction<AreaData, OcrSettingsData, String> ocr() {
        return (area, preset) -> {
            try {
                String text = emuManager.readText(EMULATOR_NUMBER, area.topLeft(), area.bottomRight(), preset, true);
                return text == null ? "" : text.trim();
            } catch (IOException | OcrException e) {
                logDebug(line("Text was not readable: " + e.getMessage()));
                return "";
            }
        };
    }

    private static BufferedImage image(RawImageData frame) {
        return ImageConverter.toBufferedImage(frame);
    }

    private static String line(String note) {
        return "SmallCityFurnace | " + note;
    }
}
