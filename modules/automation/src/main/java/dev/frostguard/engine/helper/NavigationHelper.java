package dev.frostguard.engine.helper;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpMessageSeverityEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.diagnostics.DiagnosticSnapshotStore;
import dev.frostguard.engine.calibration.AdaptiveCalibrationEngine;
import dev.frostguard.engine.calibration.TransitionCategory;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.error.HomeNotFoundException;
import dev.frostguard.engine.error.LoggedInElsewhereException;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.error.ProfileInReconnectStateException;
import dev.frostguard.engine.schedule.LoggedInElsewherePolicy;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.nav.ButtonConstants;
import dev.frostguard.engine.nav.WorldSearchStrip;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.CommonOCRSettings;
import dev.frostguard.engine.nav.HorizontalStripSeeker;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.nav.SidebarSection;
import dev.frostguard.engine.nav.ShopTab;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.service.LoggingService;
import dev.frostguard.vision.logging.ProfileContextLogger;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.match.OpenCvPatternLocator;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;

// Screen location verification and cross-screen navigation for
// primary game views and auxiliary menus.
public class NavigationHelper {

    private static final int MAX_INTEL_NAV_PASSES = 3;
    private static final int BANK_NAVIGATION_ATTEMPTS = 2;
    private static final long BANK_INTERFACE_SETTLE_MS = 1500L;
    private static final PointData DEALS_TAB_BAR_TOP_LEFT = new PointData(0, 80);
    private static final PointData DEALS_TAB_BAR_BOTTOM_RIGHT = new PointData(720, 190);
    // Deals uses the same Instant-ignored carousel behavior as Events.
    // Edge detection compares only the tab row. Below y=185 the selected tab's
    // page shows through, and animated pages such as Journey of Light change
    // thousands of pixels between swipes, so a stopped strip never looked
    // stable and every rewind spent its whole swipe budget.
    static final AreaData DEALS_TAB_STRIP_AREA = area(0, 80, 720, 185);
    static final PointData DEALS_TAB_LEFT_FROM = new PointData(220, 120);
    static final PointData DEALS_TAB_LEFT_TO = new PointData(340, 120);
    static final PointData DEALS_TAB_RIGHT_FROM = new PointData(500, 143);
    static final PointData DEALS_TAB_RIGHT_TO = new PointData(380, 143);
    // A 250ms pull of several hundred pixels skipped tabs. 120px over 700ms
    // moves about one tab without a fling.
    static final int DEALS_TAB_SWIPE_DURATION_MS = 700;
    static final long DEALS_TAB_SETTLE_MS = 1000L;
    static final int DEALS_TAB_EDGE_STABLE_CONFIRMATIONS = 2;
    static final int DEALS_TAB_MAX_SWIPES_PER_DIRECTION = 20;
    static final AreaData WORLD_INTEL_BUTTON_AREA = area(615, 800, 715, 1000);
    private static final TemplateSearchHelper.SearchConfig WORLD_INTEL_BUTTON_SEARCH =
            TemplateSearchHelper.SearchConfig.builder()
                    .withMaxAttempts(2)
                    .withDelay(250)
                    .withThreshold(88)
                    .withArea(WORLD_INTEL_BUTTON_AREA)
                    .build();

    private static final PointData EVENT_TAB_SEARCH_TOP_LEFT = new PointData(0, 80);
    private static final PointData EVENT_TAB_SEARCH_BOTTOM_RIGHT = new PointData(720, 210);
    // Below y=185 the selected event's animated page shows through, as on Deals.
    static final AreaData EVENT_TAB_STRIP_AREA = area(0, 80, 720, 185);
    // Horizontal Events strip ignores instant default swipes. A 250ms pull of
    // several hundred pixels skipped tabs. Each step is a 120px drag over 700ms.
    // The strip is dynamic (tab count/order changes) and may open mid-list, so seeking
    // rewinds left until the header stops changing, then walks right by a fixed pull
    // until the header stops changing again. OCR of icon tabs is unreliable; strip
    // identity uses ImageRegionStability instead.
    static final PointData EVENT_TAB_LEFT_FROM = new PointData(220, 120);
    static final PointData EVENT_TAB_LEFT_TO = new PointData(340, 120);
    static final PointData EVENT_TAB_RIGHT_FROM = new PointData(500, 143);
    static final PointData EVENT_TAB_RIGHT_TO = new PointData(380, 143);
    static final int EVENT_TAB_SWIPE_DURATION_MS = 700;
    static final long EVENT_TAB_SETTLE_MS = 1000L;
    static final int EVENT_TAB_EDGE_STABLE_CONFIRMATIONS = 2;
    // A full walk of a busy strip took up to 18 moving swipes in December 2026.
    static final int EVENT_TAB_MAX_SWIPES_PER_DIRECTION = 24;
    private static final AreaData LABYRINTH_LEADERBOARD = area(646, 185, 704, 264);
    private static final AreaData LABYRINTH_CATEGORY = area(90, 190, 320, 450);
    private static final AreaData ALLIANCE_POWER_RANKINGS = area(80, 1035, 290, 1100);
    private static final PointData RANKING_SCROLL_FROM = new PointData(360, 900);
    private static final PointData RANKING_SCROLL_TO = new PointData(360, 620);
    private static final int ALLIANCE_POWER_RANKING_SCROLLS = 23;
    private static final int ALLIANCE_POWER_RANKING_SCROLL_DURATION_MS = 250;
    private static final long ALLIANCE_POWER_ROW_LOAD_MS = 500;
    static final AreaData CRYSTAL_LAB_TUTORIAL_DISMISSAL = AreaData.of(470, 890, 490, 910);
    static final AreaData CRYSTAL_LAB_BUILDING_ANCHOR = AreaData.of(330, 600, 500, 780);
    // Clear city frames score about 99. Snow wash drops the mono score into the
    // 30s-80s, while color stays at or above 71 on the saved storm frames. Non-lab
    // views in this same region stayed at or below 49 mono and 46 color.
    static final int CRYSTAL_LAB_ANCHOR_MONO_THRESHOLD = 90;
    static final int CRYSTAL_LAB_ANCHOR_SNOW_THRESHOLD = 60;
    private static final int CRYSTAL_LAB_NAVIGATION_ATTEMPTS = 2;
    private static final String CRYSTAL_LAB_DESTINATION_ABSENT = "destination-absent";
    private static final int CRYSTAL_LAB_ANCHOR_CHECKS = 3;
    private static final int CRYSTAL_LAB_UI_CHECKS = 3;
    private static final long CRYSTAL_LAB_CHECK_DELAY_MS = 500L;
    private static final long CRYSTAL_LAB_CITY_SETTLE_MS = 1_000L;
    private static final long BUILDING_NAVIGATION_SETTLE_MS = 500L;
    private static final long SURVIVOR_STATUS_OPEN_SETTLE_MS = 1_200L;
    private static final int FARM_ENTRY_SCROLL_ATTEMPTS = 3;
    private static final int FARM_PAN_ATTEMPTS = 3;
    // A slow drag limits the City camera's inertia.
    private static final int FARM_PAN_DURATION_MS = 1_000;
    private static final long FARM_PAN_SETTLE_MS = 1_000L;

    private final TemplateSearchHelper searcher;
    private final EmulatorController emu;
    private final String device;
    private final TapInteractionService taps;
    private final ProfileContextLogger log;
    private final AccountDescriptor profile;
    private final String accountName;
    private final LoggingService logs;
    private final SidebarNavigator sidebar;
    private final ShopNavigator shops;

    public NavigationHelper(EmulatorController emuManager, String emulatorNumber,
                            AccountDescriptor profile) {
        this.emu = emuManager;
        this.device = emulatorNumber;
        this.taps = TapInteractionService.forController(emuManager, emulatorNumber);
        this.searcher = new TemplateSearchHelper(emuManager, emulatorNumber, profile);
        this.log = new ProfileContextLogger(NavigationHelper.class, profile);
        this.profile = profile;
        this.accountName = profile.getName();
        this.logs = LoggingService.obtain();
        this.sidebar = new SidebarNavigator(emuManager, emulatorNumber, profile);
        this.shops = new ShopNavigator(emuManager, emulatorNumber, profile);
    }

    // ── alliance menu ────────────────────────────────────────────────

    public boolean navigateToAllianceMenu(AllianceMenu menu) {
        sidebar.clearMapOverlays();
        taps.tapInside(ButtonConstants.BOTTOM_MENU_ALLIANCE_BUTTON);
        interruptibleWait(1000);

        TemplatesEnum tpl;
        if (menu == AllianceMenu.WAR) tpl = TemplatesEnum.ALLIANCE_WAR_BUTTON;
        else if (menu == AllianceMenu.CHESTS) tpl = TemplatesEnum.ALLIANCE_CHEST_BUTTON;
        else if (menu == AllianceMenu.TERRITORY) tpl = TemplatesEnum.ALLIANCE_TERRITORY_BUTTON;
        else if (menu == AllianceMenu.SHOP) tpl = TemplatesEnum.ALLIANCE_SHOP_BUTTON;
        else if (menu == AllianceMenu.TECH) tpl = TemplatesEnum.ALLIANCE_TECH_BUTTON;
        else if (menu == AllianceMenu.HELP) tpl = TemplatesEnum.ALLIANCE_HELP_BUTTON;
        else tpl = TemplatesEnum.ALLIANCE_TRIUMPH_BUTTON;

        ImageSearchResultData hit = searcher.locatePattern(tpl,
                SearchConfigConstants.SINGLE_WITH_RETRIES);
        // Amanda 2026-12-13: Alliance hub showed Tech with a red "25" badge; the
        // default template miss left nav-failed while the button was on screen.
        if (!hit.isFound() && menu == AllianceMenu.TECH) {
            TemplateSearchHelper.SearchConfig relaxed = TemplateSearchHelper.SearchConfig.builder()
                    .withMaxAttempts(2)
                    .withDelay(300)
                    .withThreshold(75)
                    .build();
            hit = searcher.locatePattern(tpl, relaxed);
            if (!hit.isFound() && tapAllianceTechByLabel()) {
                return true;
            }
        }
        if (!hit.isFound()) return false;
        taps.tapInside(hit, 1, 1000);
        return true;
    }

    /**
     * OCR fallback when the Tech icon is occluded by a donation badge.
     * Grid slot for Tech on the Alliance hub is the lower-middle right tile.
     */
    private boolean tapAllianceTechByLabel() {
        try {
            // Badge glare often wrecks default OCR; letter-only SPARSE recovers "Tech".
            OcrSettingsData gridSettings = OcrSettingsData.builder()
                    .textLayout(OcrSettingsData.TextLayout.SPARSE)
                    .allowedGlyphs("abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ ")
                    .build();
            String grid = emu.readText(device, new PointData(60, 560), new PointData(660, 1020), gridSettings);
            String letters = grid == null ? ""
                    : grid.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
            if (!letters.contains("tech")) {
                return false;
            }
            broadcastInfo("Alliance Tech label OCR confirmed; tapping the Tech grid slot");
            taps.tapInside(new AreaData(new PointData(470, 760), new PointData(620, 900)), 1, 1000);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    public boolean navigateToLabyrinth() {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        return navigateToSidebarDestination(SidebarDestination.LAND_OF_HEROES);
    }

    /**
     * Reaches a supported new City building through Survivor Status and leaves
     * the camera unfocused so the caller can perform its own interaction.
     */
    public boolean navigateToBuilding(BuildingDestination destination) {
        return navigateToBuilding(destination, true);
    }

    /**
     * Reaches a supported new City building while making Farm-entry absence either required or optional.
     */
    public boolean navigateToBuilding(BuildingDestination destination, boolean farmExpected) {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        broadcastInfo("Navigating through Survivor Status to " + destination.displayName());
        tapSurvivorStatusEntry();
        waitForSurvivorStatusOpen();

        if (destination == BuildingDestination.BAKERY) {
            swipeToBakeryEntry();
            waitForBuildingTransition();
        } else if (destination == BuildingDestination.FARM) {
            if (!scrollUntilFarmEntryVisible()) {
                // Capture before Back so the frame still shows the Survivor Status list.
                String snapshot = farmExpected
                        ? retainDiagnosticSnapshot("buildingnavigation", "farm-entry-missing") : null;
                pressBackFromSurvivorStatus();
                if (farmExpected) {
                    broadcastWarn("Farm entry was not confirmed after the bounded Survivor Status scroll; "
                            + snapshot);
                } else {
                    broadcastInfo("Farm entry was not confirmed; Farm is optional for this visit.");
                }
                return false;
            }
        }

        tapBuildingEntry(destination);
        waitForBuildingTransition();
        tapBuildingGo(destination);
        waitForBuildingTransition();
        tapBuildingUnfocusArea(destination);
        waitForBuildingTransition();
        if (!isCityAnchorVisible()) {
            waitForBuildingTransition();
            if (!isCityAnchorVisible()) {
                broadcastInfo(destination.displayName()
                        + " stayed covered after leaving focused mode; pressing Back once");
                pressBackFromSurvivorStatus();
                waitForBuildingTransition();
            }
        }
        broadcastInfo("Building navigation completed without an action confirmation: "
                + destination.displayName());
        return true;
    }

    /**
     * Pans the City from the Bakery view until the Farm's reward is on screen.
     * Returns the Farm anchor, or null when the Farm cannot be brought into view.
     */
    public PointData panToFarmFromBakery() {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        ImageSearchResultData anchor = locateFarmAnchor();
        if (!anchor.isFound()) {
            broadcastInfo("Farm building is not visible beside the Bakery");
            return null;
        }
        for (int pan = 1; pan <= FARM_PAN_ATTEMPTS && !FarmCityView.rewardInView(anchor.getPoint()); pan++) {
            broadcastInfo("Panning the City toward the Farm, attempt " + pan + "/" + FARM_PAN_ATTEMPTS
                    + "; anchor=" + anchor.getPoint());
            panCity(CommonGameAreas.FARM_PAN_FROM, FarmCityView.panTarget(anchor.getPoint()));
            waitForFarmPan();
            anchor = locateFarmAnchor();
            if (!anchor.isFound()) {
                broadcastInfo("Farm building was lost after panning the City");
                return null;
            }
        }
        if (!FarmCityView.rewardInView(anchor.getPoint())) {
            broadcastInfo("Farm reward area stayed off screen after panning; anchor=" + anchor.getPoint());
            return null;
        }
        return anchor.getPoint();
    }

    ImageSearchResultData locateFarmAnchor() {
        return searcher.locatePatternMono(FarmCityView.anchorTemplate(), FarmCityView.anchorSearch());
    }

    void panCity(PointData from, PointData to) {
        emu.swipeScreen(device, from, to, FARM_PAN_DURATION_MS);
    }

    void waitForFarmPan() {
        interruptibleWait(FARM_PAN_SETTLE_MS);
    }

    void tapSurvivorStatusEntry() {
        taps.tapInside(CommonGameAreas.SURVIVOR_STATUS_ENTRY);
    }

    void swipeToFarmEntry() {
        emu.swipeScreen(device, CommonGameAreas.SURVIVOR_STATUS_FARM_SCROLL_FROM,
                CommonGameAreas.SURVIVOR_STATUS_FARM_SCROLL_TO,
                CommonGameAreas.SURVIVOR_STATUS_FARM_SCROLL_MS);
    }

    void swipeToBakeryEntry() {
        emu.swipeScreen(device, CommonGameAreas.SURVIVOR_STATUS_BAKERY_RESET_FROM,
                CommonGameAreas.SURVIVOR_STATUS_BAKERY_RESET_TO);
    }

    boolean isFarmEntryVisible() {
        try {
            String text = emu.readText(device, CommonGameAreas.SURVIVOR_STATUS_FARM_NAME.topLeft(),
                    CommonGameAreas.SURVIVOR_STATUS_FARM_NAME.bottomRight(),
                    CommonOCRSettings.SURVIVOR_STATUS_BUILDING_NAME_SETTINGS);
            return text != null && text.toLowerCase(java.util.Locale.ROOT).contains("farm");
        } catch (Exception exception) {
            broadcastWarn("Could not read the Farm Survivor Status entry: "
                    + exception.getClass().getSimpleName());
            return false;
        }
    }

    void tapBuildingEntry(BuildingDestination destination) {
        taps.tapInside(destination.entryArea());
    }

    void tapBuildingGo(BuildingDestination destination) {
        taps.tapInside(destination.goArea());
    }

    void tapBuildingUnfocusArea(BuildingDestination destination) {
        taps.tapInside(destination.unfocusArea());
    }

    boolean isCityAnchorVisible() {
        return searcher.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                SearchConfigConstants.DEFAULT_SINGLE).isFound();
    }

    void pressBackFromSurvivorStatus() {
        emu.pressBack(device);
    }

    void waitForBuildingTransition() {
        interruptibleWait(BUILDING_NAVIGATION_SETTLE_MS);
    }

    void waitForSurvivorStatusOpen() {
        interruptibleWait(SURVIVOR_STATUS_OPEN_SETTLE_MS);
    }

    boolean scrollUntilFarmEntryVisible() {
        if (isFarmEntryVisible()) {
            return true;
        }
        for (int scroll = 1; scroll <= FARM_ENTRY_SCROLL_ATTEMPTS; scroll++) {
            swipeToFarmEntry();
            waitForBuildingTransition();
            if (isFarmEntryVisible()) {
                return true;
            }
        }
        return false;
    }

    /** Completes the Crystal Laboratory city transition after its Daily sidebar destination is selected. */
    private boolean navigateToCrystalLaboratory() {
        lastCrystalLabFailureReason = null;
        String finalFailure = null;
        for (int attempt = 1; attempt <= CRYSTAL_LAB_NAVIGATION_ATTEMPTS; attempt++) {
            SidebarRowLookup.Status sidebarStatus = crystalLabSidebarProbe();
            if (sidebarStatus == SidebarRowLookup.Status.DESTINATION_ABSENT) {
                // The Daily row is missing while the building is locked, and can be hidden
                // once today's mission is complete. Surface that distinctly so the routine can park.
                broadcastInfo("Crystal Laboratory row is absent from the Daily sidebar after a completed scan");
                closeSidebarQuietly();
                lastCrystalLabFailureReason = CRYSTAL_LAB_DESTINATION_ABSENT;
                return false;
            }
            if (!navigateToDirectSidebarDestination(SidebarDestination.CRYSTAL_LABORATORY)) {
                finalFailure = "sidebar-navigation-failed";
            } else {
                tapCrystalLabTutorialDismissal();
                waitForCrystalLabTransition(CRYSTAL_LAB_CITY_SETTLE_MS);

                ImageSearchResultData anchor = locateCrystalLabBuildingAnchor();
                if (anchor == null || !anchor.isFound()) {
                    finalFailure = "building-anchor-missing";
                } else {
                    tapCrystalLabBuildingAnchor(anchor);
                    waitForCrystalLabTransition(CRYSTAL_LAB_CITY_SETTLE_MS);
                    if (isCrystalLabInterfaceVisible()) {
                        lastCrystalLabFailureReason = null;
                        broadcastInfo("Crystal Laboratory destination verified");
                        return true;
                    }
                    finalFailure = "screen-validation-failed";
                }
            }

            if (attempt < CRYSTAL_LAB_NAVIGATION_ATTEMPTS) {
                broadcastWarn("Crystal Laboratory navigation attempt " + attempt + "/"
                        + CRYSTAL_LAB_NAVIGATION_ATTEMPTS + " was not confirmed; recovering Home");
                ensureCorrectScreenLocation(LaunchPoint.HOME);
            }
        }

        String snapshot = finalFailure == null
                || "sidebar-navigation-failed".equals(finalFailure)
                ? "snapshot=not-applicable"
                : retainCrystalLabDiagnosticSnapshot(finalFailure);
        broadcastWarn("Crystal Laboratory navigation failed after " + CRYSTAL_LAB_NAVIGATION_ATTEMPTS
                + " bounded attempts; reason=" + finalFailure + "; " + snapshot);
        lastCrystalLabFailureReason = finalFailure;
        return false;
    }

    /** Overridable for navigation state-machine tests. */
    SidebarRowLookup.Status crystalLabSidebarProbe() {
        return findSidebarDestinationRowWithStatus(SidebarDestination.CRYSTAL_LABORATORY).status();
    }

    private volatile String lastCrystalLabFailureReason;

    /** Most recent Crystal Lab navigation failure reason for routine scheduling decisions. */
    public String lastCrystalLabFailureReason() {
        return lastCrystalLabFailureReason;
    }

    private void closeSidebarQuietly() {
        try {
            closeSidebar();
        } catch (RuntimeException ignored) {
            // Best-effort cleanup after an absent destination scan.
        }
    }

    ImageSearchResultData locateCrystalLabBuildingAnchor() {
        ImageSearchResultData anchor = searcher.locatePatternMono(TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                crystalLabAnchorSearch(CRYSTAL_LAB_ANCHOR_MONO_THRESHOLD));
        if (anchor != null && anchor.isFound()) {
            return anchor;
        }
        // Snowfall stays on even when the game's weather display is reduced, and it
        // washes the mono gem below 90 while the same region stays distinctive in color.
        ImageSearchResultData snow = searcher.locatePattern(TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                crystalLabAnchorSearch(CRYSTAL_LAB_ANCHOR_SNOW_THRESHOLD));
        if (snow != null && snow.isFound()) {
            broadcastDebug("Crystal Laboratory anchor confirmed in color after the mono search missed");
        }
        return snow;
    }

    static ImageSearchResultData matchCrystalLabBuildingAnchor(byte[] frame) {
        ImageSearchResultData anchor = OpenCvPatternLocator.locatePatternMono(
                frame,
                TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                CRYSTAL_LAB_BUILDING_ANCHOR.topLeft(),
                CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight(),
                CRYSTAL_LAB_ANCHOR_MONO_THRESHOLD);
        if (anchor != null && anchor.isFound()) {
            return anchor;
        }
        return OpenCvPatternLocator.locatePattern(
                frame,
                TemplatesEnum.CRYSTAL_LAB_BUILDING_ANCHOR,
                CRYSTAL_LAB_BUILDING_ANCHOR.topLeft(),
                CRYSTAL_LAB_BUILDING_ANCHOR.bottomRight(),
                CRYSTAL_LAB_ANCHOR_SNOW_THRESHOLD);
    }

    private static TemplateSearchHelper.SearchConfig crystalLabAnchorSearch(int threshold) {
        return TemplateSearchHelper.SearchConfig.builder()
                .withArea(CRYSTAL_LAB_BUILDING_ANCHOR)
                .withMaxAttempts(CRYSTAL_LAB_ANCHOR_CHECKS)
                .withDelay(CRYSTAL_LAB_CHECK_DELAY_MS)
                .withThreshold(threshold)
                .build();
    }

    boolean isCrystalLabInterfaceVisible() {
        for (int check = 1; check <= CRYSTAL_LAB_UI_CHECKS; check++) {
            ImageSearchResultData result = locateCrystalLabInterface();
            if (result != null && result.isFound()) {
                return true;
            }
            if (check < CRYSTAL_LAB_UI_CHECKS) {
                waitForCrystalLabTransition(CRYSTAL_LAB_CHECK_DELAY_MS);
            }
        }
        return false;
    }

    ImageSearchResultData locateCrystalLabInterface() {
        return searcher.locatePattern(TemplatesEnum.VALIDATION_CRYSTAL_LAB_UI,
                TemplateSearchHelper.SearchConfig.builder().withThreshold(90).build());
    }

    void tapCrystalLabTutorialDismissal() {
        taps.tapInside(CRYSTAL_LAB_TUTORIAL_DISMISSAL);
    }

    void tapCrystalLabBuildingAnchor(ImageSearchResultData anchor) {
        taps.tapInside(anchor);
    }

    void waitForCrystalLabTransition(long milliseconds) {
        interruptibleWait(milliseconds);
    }

    RawImageData captureCrystalLabDiagnosticFrame() {
        return emu.captureScreen(device);
    }

    DiagnosticSnapshotStore diagnosticSnapshotStore() {
        return DiagnosticSnapshotStore.forCurrentWorkspace();
    }

    String retainCrystalLabDiagnosticSnapshot(String type) {
        return retainDiagnosticSnapshot("crystallaboratory", type);
    }

    String retainDiagnosticSnapshot(String activity, String type) {
        try {
            RawImageData frame = captureCrystalLabDiagnosticFrame();
            try {
                ImageConverter.toBufferedImage(frame);
            } catch (RuntimeException failure) {
                return "snapshot=unavailable; reason=capture-returned-no-valid-frame";
            }
            return diagnosticSnapshotStore().write(frame, activity, profile, type, Instant.now())
                    .map(path -> "snapshot=" + path)
                    .orElse("snapshot=unavailable; reason=write-failed");
        } catch (RuntimeException failure) {
            return "snapshot=unavailable; reason=" + failure.getClass().getSimpleName();
        }
    }

    /**
     * An expanded Marching list covers every left-side button. Collapse it before
     * search, missions, the sidebar handle, or any other button in that column.
     */
    public void collapseExpandedMarchPanelIfPresent() {
        sidebar.collapseExpandedMarchPanelIfPresent();
    }

    /** Opens the world search panel and returns false when the world map stays visible. */
    public boolean openWorldSearchPanel() {
        collapseExpandedMarchPanelIfPresent();
        return WorldSearchStrip.open(new WorldSearchStrip.OpenHost() {
            @Override
            public void tapOpenButton() {
                taps.tapInside(WorldSearchStrip.OPEN_BUTTON);
            }

            @Override
            public void settle(long millis) {
                interruptibleWait(millis);
            }

            @Override
            public boolean mapToggleVisible() {
                SettledFrameScope.invalidateCurrent();
                return searcher.locatePattern(TemplatesEnum.GAME_HOME_WORLD,
                        SearchConfigConstants.DEFAULT_SINGLE).isFound();
            }

            @Override
            public void info(String message) {
                broadcastInfo(message);
            }
        });
    }

    public boolean openSidebarSection(SidebarSection section) {
        return sidebar.openSection(section);
    }

    /**
     * Opens the destination's section and scans downward until its left icon is visible.
     * The returned hit is the icon, not the row's right-side action.
     */
    public ImageSearchResultData findSidebarRow(SidebarDestination destination) {
        return sidebar.findRow(destination);
    }

    public boolean navigateToSidebarDestination(SidebarDestination destination) {
        ensureCorrectScreenLocation(LaunchPoint.ANY);
        broadcastInfo("Navigating through sidebar to " + destination);

        boolean reached;
        if (destination.openingPolicy() == SidebarDestination.OpeningPolicy.WILDERNESS_INTEL) {
            reached = navigateToWildernessIntel(destination);
        } else if (destination == SidebarDestination.CRYSTAL_LABORATORY) {
            reached = navigateToCrystalLaboratory();
            if (!reached && CRYSTAL_LAB_DESTINATION_ABSENT.equals(lastCrystalLabFailureReason)) {
                return false;
            }
        } else {
            reached = navigateToDirectSidebarDestination(destination);
        }

        if (!reached) {
            broadcastWarn("Sidebar navigation failed: " + destination);
        }
        return reached;
    }

    /**
     * Centers the city on the Research Center and confirms its selected title.
     * The sidebar can close while the camera ends up elsewhere in the city.
     */
    public boolean centerOnResearchCenter() {
        for (int attempt = 1; attempt <= 2; attempt++) {
            if (!navigateToSidebarDestination(SidebarDestination.RESEARCH_CENTER)) {
                if (attempt == 2) {
                    return false;
                }
                // The Go retry can still leave the City sidebar open. Close it so the
                // second centering pass starts from a fresh City section.
                broadcastDebug("Research Center sidebar navigation failed; closing the sidebar and retrying once");
                closeSidebar();
                continue;
            }
            String title = "";
            for (int check = 0; check < 2; check++) {
                if (check > 0) {
                    waitForResearchCenterTitle();
                }
                title = readResearchCenterTitle();
                if (ResearchCenterAnchor.isResearchCenter(title)) {
                    return true;
                }
                if (ResearchCenterAnchor.isWarAcademy(title)
                        && hopFromWarAcademyToResearchCenter()) {
                    return true;
                }
            }
            broadcastWarn("Research Center was not centered after sidebar navigation; attempt=" + attempt
                    + "/2, titleOcr='" + title + "'");
            if (attempt == 1) {
                // Reopening City resets the list to the top, where Research Center sits
                // above War Academy. A reused viewport can leave only the lower row.
                closeSidebar();
            }
        }
        return false;
    }

    /**
     * After regular research is finished, the City Tech Research section keeps
     * only the War Academy row. The Research Center remains up and to the left
     * of that selected building.
     */
    boolean hopFromWarAcademyToResearchCenter() {
        broadcastInfo("War Academy was centered; tapping the Research Center up and to the left");
        tapResearchCenterBesideWarAcademy();
        waitForResearchCenterTitle();
        String title = readResearchCenterTitle();
        if (ResearchCenterAnchor.isResearchCenter(title)) {
            return true;
        }
        broadcastWarn("Research Center hop from War Academy missed; titleOcr='" + title + "'");
        return false;
    }

    void tapResearchCenterBesideWarAcademy() {
        taps.tapInside(CommonGameAreas.RESEARCH_CENTER_BESIDE_WAR_ACADEMY, 1, 800);
    }

    /**
     * Centers the city on War Academy. One remaining Research Center icon is
     * War Academy only when regular research is finished; otherwise that single
     * row is the Research Center and War Academy is still locked.
     */
    public WarAcademyCenterOutcome centerOnWarAcademy() {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        if (!openSidebarSection(SidebarSection.CITY)) {
            return WarAcademyCenterOutcome.FAILED;
        }
        revealWarAcademySidebarRows();
        List<ImageSearchResultData> rows = locateResearchCenterIcons();
        if (rows.isEmpty()) {
            broadcastWarn("No Research Center or War Academy row was visible in the City sidebar");
            return WarAcademyCenterOutcome.FAILED;
        }
        List<ImageSearchResultData> candidates = rows.stream()
                .sorted(Comparator.comparingInt((ImageSearchResultData row) -> row.getPoint().getY()).reversed())
                .toList();
        for (int index = 0; index < candidates.size(); index++) {
            if (index > 0) {
                closeSidebar();
                if (!openSidebarSection(SidebarSection.CITY)) {
                    return WarAcademyCenterOutcome.FAILED;
                }
                revealWarAcademySidebarRows();
                rows = locateResearchCenterIcons();
                candidates = rows.stream()
                        .sorted(Comparator.comparingInt((ImageSearchResultData row) -> row.getPoint().getY()).reversed())
                        .toList();
                if (index >= candidates.size()) {
                    break;
                }
            }
            ImageSearchResultData row = candidates.get(index);
            taps.tapInside(SidebarNavigator.rowActionAreaFor(row), 1, 1500);
            String title = "";
            for (int check = 0; check < 2; check++) {
                if (check > 0) {
                    waitForResearchCenterTitle();
                }
                title = readResearchCenterTitle();
                if (ResearchCenterAnchor.isWarAcademy(title)) {
                    return WarAcademyCenterOutcome.REACHED;
                }
            }
            if (ResearchCenterAnchor.isResearchCenter(title) && candidates.size() == 1) {
                broadcastInfo("Only the Research Center is present; War Academy is not unlocked");
                return WarAcademyCenterOutcome.NOT_UNLOCKED;
            }
            broadcastWarn("War Academy row " + (index + 1) + "/" + candidates.size()
                    + " opened titleOcr='" + title + "'");
        }
        return WarAcademyCenterOutcome.FAILED;
    }

    void revealWarAcademySidebarRows() {
        emu.swipeScreen(device, new PointData(240, 760), new PointData(240, 280), 800);
        interruptibleWait(400L);
        emu.swipeScreen(device, new PointData(240, 760), new PointData(240, 280), 800);
        interruptibleWait(500L);
    }

    List<ImageSearchResultData> locateResearchCenterIcons() {
        AreaData column = CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN;
        List<ImageSearchResultData> rows = emu.locateAllPatterns(
                device,
                TemplatesEnum.GAME_HOME_SHORTCUTS_RESEARCH_CENTER,
                column.topLeft(),
                column.bottomRight(),
                85.0,
                5);
        return rows == null ? List.of() : rows.stream().filter(ImageSearchResultData::isFound).toList();
    }

    String readResearchCenterTitle() {
        SettledFrameScope.invalidateCurrent();
        return ResearchCenterAnchor.readTitle(SettledFrameScope.currentOrCapture(emu, device));
    }

    void waitForResearchCenterTitle() {
        interruptibleWait(800L);
    }

    boolean navigateToDirectSidebarDestination(SidebarDestination destination) {
        return sidebar.navigateTo(destination);
    }

    /**
     * Opens Intel through the detected Wilderness shortcut and verifies the destination screen.
     * The caller gets a bounded false result when the shortcut or destination cannot be confirmed.
     */
    public boolean openIntelFromWilderness() {
        ensureCorrectScreenLocation(LaunchPoint.WORLD);
        if (isIntelScreenActive()) {
            broadcastInfo("Intel screen already active before Wilderness shortcut");
            return true;
        }
        boolean tappedShortcut = false;
        for (int pass = 1; pass <= MAX_INTEL_NAV_PASSES; pass++) {
            ImageSearchResultData button = locateIntelShortcut();
            if (button == null || !button.isFound()) {
                if (isIntelScreenActive()) {
                    broadcastInfo("Intel destination verified while Wilderness shortcut was absent, pass "
                            + pass + "/" + MAX_INTEL_NAV_PASSES);
                    return true;
                }
                broadcastInfo("Wilderness Intel shortcut absent, pass " + pass + "/"
                        + MAX_INTEL_NAV_PASSES);
                if (!waitForIntelTransition(350)) {
                    return false;
                }
                continue;
            }

            broadcastInfo("Wilderness Intel shortcut found and tapped, pass " + pass + "/"
                    + MAX_INTEL_NAV_PASSES);
            tapIntelShortcut(button);
            tappedShortcut = true;
            if (!waitForIntelTransition(1200)) {
                return false;
            }
            if (isIntelScreenActive()) {
                broadcastInfo("Intel destination verified after Wilderness shortcut");
                return true;
            }
            broadcastInfo("Wilderness Intel shortcut did not open the Intel map, pass " + pass
                    + "/" + MAX_INTEL_NAV_PASSES);
            if (!waitForIntelTransition(400)) {
                return false;
            }
        }
        broadcastWarn("Failed to verify Intel destination after the bounded Wilderness attempts");
        return false;
    }

    boolean navigateToWildernessIntel(SidebarDestination destination) {
        SidebarRowLookup lookup = findSidebarDestinationRowWithStatus(destination);
        if (lookup.status() == SidebarRowLookup.Status.SIDEBAR_UNAVAILABLE) {
            broadcastWarn("Sidebar navigation failed before validating " + destination);
            return false;
        }
        if (!lookup.isFound()) {
            broadcastInfo("Sidebar destination unavailable after bounded scan: " + destination);
            if (!closeSidebar()) {
                broadcastWarn("Failed to close Daily sidebar after missing " + destination);
            }
            return false;
        }
        broadcastInfo("Sidebar row validated; closing Daily before opening " + destination);
        if (!closeSidebar()) {
            broadcastWarn("Failed to close Daily sidebar before opening " + destination);
            return false;
        }
        boolean reached = openIntelFromWilderness();
        if (!reached) {
            broadcastWarn("Sidebar navigation failed: Intel destination was not verified");
        }
        return reached;
    }

    ImageSearchResultData locateIntelShortcut() {
        return searcher.locatePattern(TemplatesEnum.GAME_HOME_INTEL, WORLD_INTEL_BUTTON_SEARCH);
    }

    void tapIntelShortcut(ImageSearchResultData button) {
        taps.tapInside(button);
    }

    boolean isIntelScreenActive() {
        AdaptiveCalibrationEngine calibration = AdaptiveCalibrationEngine.obtain();
        long startNs = System.nanoTime();
        for (int probe = 1; probe <= 3; probe++) {
            long attemptStartNs = System.nanoTime();
            ImageSearchResultData screenOne = searcher.locatePattern(TemplatesEnum.INTEL_SCREEN_1,
                    SearchConfigConstants.DEFAULT_SINGLE);
            if (screenOne != null && screenOne.isFound()) {
                long totalMs = (System.nanoTime() - startNs) / 1_000_000L;
                calibration.recordVerification(device, TransitionCategory.MENU_TRANSITION, totalMs, probe, true);
                return true;
            }
            ImageSearchResultData screenTwo = searcher.locatePattern(TemplatesEnum.INTEL_SCREEN_2,
                    SearchConfigConstants.DEFAULT_SINGLE);
            if (screenTwo != null && screenTwo.isFound()) {
                long totalMs = (System.nanoTime() - startNs) / 1_000_000L;
                calibration.recordVerification(device, TransitionCategory.MENU_TRANSITION, totalMs, probe, true);
                return true;
            }
            if (probe < 3) {
                long attemptElapsedMs = (System.nanoTime() - attemptStartNs) / 1_000_000L;
                long waitMs = calibration.nextPollDelayMs(
                        device, TransitionCategory.MENU_TRANSITION, 350L, attemptElapsedMs, probe);
                if (waitMs > 0L && !waitForIntelTransition(waitMs)) {
                    return false;
                }
            }
        }
        long totalMs = (System.nanoTime() - startNs) / 1_000_000L;
        calibration.recordVerification(device, TransitionCategory.MENU_TRANSITION, totalMs, 3, false);
        return false;
    }

    boolean waitForIntelTransition(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            broadcastWarn("Intel navigation interrupted while waiting for screen confirmation");
            return false;
        }
    }

    public ImageSearchResultData findSidebarDestinationRow(SidebarDestination destination) {
        ensureCorrectScreenLocation(LaunchPoint.ANY);
        return sidebar.findRow(destination);
    }

    public SidebarRowLookup findSidebarDestinationRowWithStatus(SidebarDestination destination) {
        ensureCorrectScreenLocation(LaunchPoint.ANY);
        return sidebar.findRowWithStatus(destination);
    }

    public boolean closeSidebar() {
        return sidebar.close();
    }

    public boolean navigateToShop(ShopTab target) {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        broadcastInfo("Navigating to shop tab " + target.displayName());
        boolean reached = shops.navigateTo(target);
        if (!reached) {
            broadcastWarn("Shop navigation failed: " + target.displayName());
        }
        return reached;
    }

    public void navigateToLabyrinthRanking() {
        if (!navigateToLabyrinth()) {
            throw new IllegalStateException("Land of Heroes entry was not found in the Daily sidebar");
        }
        taps.tapInside(LABYRINTH_LEADERBOARD, 1, 2_500);
        for (int attempt = 1; attempt <= 3; attempt++) {
            taps.tapInside(LABYRINTH_CATEGORY, 1, 1_500);
            if (headerContains("THE LABYRINTH")) {
                return;
            }
        }
        throw new IllegalStateException("The Labyrinth ranking did not open");
    }

    public void navigateToPowerRanking() {
        ensureCorrectScreenLocation(LaunchPoint.HOME);
        taps.tapInside(CommonGameAreas.BOTTOM_MENU_ALLIANCE_BUTTON, 1, 2_000);
        ImageSearchResultData allianceAnchor = searcher.locatePattern(
                TemplatesEnum.ALLIANCE_WAR_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!allianceAnchor.isFound()) {
            throw new IllegalStateException("Alliance menu did not open");
        }
        taps.tapInside(ALLIANCE_POWER_RANKINGS, 1, 2_500);
        if (!headerContains("ALLIANCE RANKING")) {
            throw new IllegalStateException("Power Ranking did not open");
        }
        interruptibleWait(5_000);
        for (int index = 0; index < ALLIANCE_POWER_RANKING_SCROLLS; index++) {
            emu.swipeScreen(device, RANKING_SCROLL_FROM, RANKING_SCROLL_TO,
                    ALLIANCE_POWER_RANKING_SCROLL_DURATION_MS);
            interruptibleWait(ALLIANCE_POWER_ROW_LOAD_MS);
        }
        interruptibleWait(5_000);
    }

    private boolean headerContains(String expected) {
        try {
            String header = emu.readText(device, new PointData(70, 0), new PointData(500, 80));
            return header != null && header.toUpperCase(java.util.Locale.ROOT).contains(expected);
        } catch (Exception exception) {
            log.warn("Could not verify screen header: " + exception.getMessage());
            return false;
        }
    }

    private static AreaData area(int x1, int y1, int x2, int y2) {
        return new AreaData(new PointData(x1, y1), new PointData(x2, y2));
    }

    // ── Deals destinations ────────────────────────────────────────────

    /** Opens and verifies one of the supported destinations inside Deals. */
    public boolean navigateToDeals(DealsTarget target) {
        return switch (target) {
            case BANK -> navigateToBankDealsTab();
            case JOURNEY_OF_LIGHT -> openJourneyOfLight() == DealsDestinationResult.REACHED;
        };
    }

    private boolean navigateToBankDealsTab() {
        broadcastInfo("Navigating to Bank through Deals");
        for (int attempt = 1; attempt <= BANK_NAVIGATION_ATTEMPTS; attempt++) {
            if (attempt > 1) {
                broadcastInfo("Retrying Bank navigation after the destination was not verified");
                ensureCorrectScreenLocation(LaunchPoint.HOME);
            }
            if (!openDealsPanel(2000L)) {
                broadcastWarn("Bank navigation attempt " + attempt + "/" + BANK_NAVIGATION_ATTEMPTS
                        + " could not open Deals");
                continue;
            }
            ImageSearchResultData bank = seekDealsTabAcrossStrip(TemplatesEnum.EVENTS_DEALS_BANK);
            if (!bank.isFound()) {
                broadcastWarn("Bank tab not found in Deals on attempt " + attempt + "/"
                        + BANK_NAVIGATION_ATTEMPTS);
                continue;
            }
            taps.tapInside(bank);
            interruptibleWait(BANK_INTERFACE_SETTLE_MS);
            String evidence = findBankInterfaceEvidence();
            if (evidence != null) {
                broadcastInfo("Reached Bank in Deals; verified by " + evidence);
                return true;
            }
            broadcastWarn("Bank candidate was tapped, but bank controls were not detected on attempt "
                    + attempt + "/" + BANK_NAVIGATION_ATTEMPTS);
        }
        broadcastWarn("Bank navigation failed after " + BANK_NAVIGATION_ATTEMPTS + " attempts");
        return false;
    }

    private ImageSearchResultData seekDealsTabAcrossStrip(TemplatesEnum template) {
        return HorizontalStripSeeker.seek(
                stripSeekHost("Deals tab"),
                dealsTabStrip(),
                EventTabStrip.INSTANCE,
                "Deals tab",
                () -> locateDealsTab(template)).target();
    }

    private HorizontalStripSeeker.Config dealsTabStrip() {
        return new HorizontalStripSeeker.Config(
                DEALS_TAB_STRIP_AREA,
                DEALS_TAB_LEFT_FROM,
                DEALS_TAB_LEFT_TO,
                DEALS_TAB_RIGHT_FROM,
                DEALS_TAB_RIGHT_TO,
                DEALS_TAB_SWIPE_DURATION_MS,
                DEALS_TAB_SETTLE_MS,
                DEALS_TAB_EDGE_STABLE_CONFIRMATIONS,
                DEALS_TAB_MAX_SWIPES_PER_DIRECTION);
    }

    private TemplateSearchHelper.SearchConfig dealsTabSearch() {
        return TemplateSearchHelper.SearchConfig.builder()
                .withMaxAttempts(1)
                .withThreshold(90)
                .withDelay(300L)
                .withCoordinates(DEALS_TAB_BAR_TOP_LEFT, DEALS_TAB_BAR_BOTTOM_RIGHT)
                .build();
    }

    private ImageSearchResultData locateDealsTab(TemplatesEnum template) {
        return searcher.locatePattern(template, dealsTabSearch());
    }

    private String findBankInterfaceEvidence() {
        if (searcher.locatePattern(TemplatesEnum.EVENTS_DEALS_BANK_WITHDRAW,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()) return "withdraw control";
        if (searcher.locatePattern(TemplatesEnum.EVENTS_DEALS_BANK_INDEPOSIT,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()) return "active-deposit control";
        if (searcher.locatePattern(TemplatesEnum.EVENTS_DEALS_BANK_DEPOSIT,
                SearchConfigConstants.DEFAULT_SINGLE).isFound()) return "deposit control";
        return null;
    }

    /**
     * Scrolls the Deals tab strip the same way Bank does. A missing tab after
     * that walk means the event is not offered. Failing to open Deals stays a
     * separate navigation failure.
     */
    public DealsDestinationResult openJourneyOfLight() {
        broadcastInfo("Navigating to Journey of Light through Deals");
        if (!openDealsPanel(1500L)) {
            broadcastWarn("Journey of Light navigation could not open Deals");
            return DealsDestinationResult.PANEL_CLOSED;
        }
        ImageSearchResultData tab = seekJourneyOfLightTab();
        if (!tab.isFound()) {
            broadcastInfo("Journey of Light tab is not on the Deals strip after scrolling");
            return DealsDestinationResult.TAB_ABSENT;
        }
        taps.tapInside(tab);
        interruptibleWait(500L);
        taps.tapInside(new AreaData(new PointData(50, 220), new PointData(350, 260)));
        interruptibleWait(500L);
        broadcastInfo("Reached Journey of Light and selected its main tab");
        return DealsDestinationResult.REACHED;
    }

    private ImageSearchResultData seekJourneyOfLightTab() {
        return HorizontalStripSeeker.seek(
                stripSeekHost("Journey of Light tab"),
                dealsTabStrip(),
                EventTabStrip.INSTANCE,
                "Journey of Light tab",
                this::locateJourneyOfLightTab).target();
    }

    private ImageSearchResultData locateJourneyOfLightTab() {
        ImageSearchResultData selected = locateDealsTab(TemplatesEnum.JOURNEY_OF_LIGHT_TAB);
        if (selected.isFound()) {
            return selected;
        }
        return locateDealsTab(TemplatesEnum.JOURNEY_OF_LIGHT_UNSELECTED_TAB);
    }

    private boolean openDealsPanel(long settleMs) {
        ImageSearchResultData deals = searcher.locatePattern(
                TemplatesEnum.HOME_DEALS_BUTTON, SearchConfigConstants.DEFAULT_SINGLE);
        if (!deals.isFound()) return false;
        taps.tapInside(deals);
        interruptibleWait(settleMs);
        return resolveFortuneHutWish();
    }

    private boolean resolveFortuneHutWish() {
        FortuneHutWish.Result result = FortuneHutWish.resolve(new FortuneHutWish.Host() {
            @Override
            public RawImageData capture() {
                SettledFrameScope.invalidateCurrent();
                return SettledFrameScope.currentOrCapture(emu, device);
            }

            @Override
            public String read(RawImageData frame, AreaData area, OcrSettingsData settings) {
                return FortuneHutWish.recognize(frame, area, settings);
            }

            @Override
            public void tap(AreaData area) {
                taps.tapInside(area);
            }

            @Override
            public void waitMillis(long millis) {
                interruptibleWait(millis);
            }
        });
        if (result.outcome() == FortuneHutWish.Outcome.CONFIRMED) {
            broadcastInfo("Confirmed the free Mia's Fortune Hut wish with the first reward");
        }
        if (result.blocked()) {
            String type = "fortune-hut-" + result.outcome().name().toLowerCase(java.util.Locale.ROOT)
                    .replace('_', '-');
            String snapshot = EventDialogBlocker.saveEvidence(result.frame(), profile, type);
            broadcastWarn("Mia's Fortune Hut wish was left unresolved; outcome=" + result.outcome()
                    + ", evidence='" + result.evidence() + "', snapshot="
                    + (snapshot.isEmpty() ? "unavailable" : snapshot));
            return false;
        }
        return true;
    }

    // ── event menu ───────────────────────────────────────────────────

    public boolean navigateToEventMenu(EventMenu event) {
        return openEventMenu(event) == EventMenuOpenResult.REACHED;
    }

    public EventMenuOpenResult openEventMenu(EventMenu event) {
        broadcastInfo("Navigating to " + event.name());

        // open the events panel
        ImageSearchResultData evtBtn = searcher.locatePattern(
                TemplatesEnum.HOME_EVENTS_BUTTON, SearchConfigConstants.SINGLE_WITH_RETRIES);
        if (!evtBtn.isFound()) {
            broadcastWarn("Events panel missed");
            return EventMenuOpenResult.PANEL_CLOSED;
        }
        taps.tapInside(evtBtn);
        interruptibleWait(2000);

        String headerOcr = readPanelHeaderText();
        if (headerTextContains(headerOcr, "topup") || headerTextContains(headerOcr, "topupcenter")) {
            broadcastWarn("Events tap opened Top-up Center instead of Events; dismissing; headerOcr='"
                    + headerOcr + "'");
            emu.pressBack(device);
            interruptibleWait(800);
            return EventMenuOpenResult.PANEL_CLOSED;
        }

        // Overnight Tundra frames already showed Events + My Truck, but flaky header OCR
        // returned PANEL_CLOSED and aborted before the already-selected recovery path.
        // Only hard-fail when the header clearly names a different full-screen panel.
        if (!headerTextContains(headerOcr, "event")) {
            if (looksLikeWrongEventsPanel(headerOcr)) {
                broadcastWarn("Events panel header was not confirmed after tapping Events; headerOcr='"
                        + headerOcr + "'");
                return EventMenuOpenResult.PANEL_CLOSED;
            }
            broadcastWarn("Events header OCR inconclusive ('" + headerOcr
                    + "'); continuing strip seek instead of aborting");
        }

        // Detect already-visible destination content BEFORE clearing the strip selection.
        if (event == EventMenu.TUNDRA_TRUCK && isTundraTruckContentVisible()) {
            broadcastInfo("Tundra Truck content already visible after opening Events");
            return EventMenuOpenResult.REACHED;
        }

        // clear existing selection
        taps.tapInside(new AreaData(new PointData(529, 27), new PointData(635, 63)), 5, 300);
        interruptibleWait(300);

        TemplatesEnum tpl = switch (event) {
            case HERO_MISSION -> TemplatesEnum.HERO_MISSION_EVENT_TAB;
            case MERCENARY -> TemplatesEnum.MERCENARY_EVENT_TAB;
            case ALLIANCE_CHAMPIONSHIP -> TemplatesEnum.ALLIANCE_CHAMPIONSHIP_TAB;
            case ALLIANCE_MOBILIZATION -> TemplatesEnum.ALLIANCE_MOBILIZATION_TAB;
            case TUNDRA_TRUCK -> TemplatesEnum.TUNDRA_TRUCK_TAB;
        };

        HorizontalStripSeeker.Result search = seekEventTabAcrossStrip(event, tpl);
        ImageSearchResultData tab = search.target();
        if (!tab.isFound()) {
            if (event == EventMenu.TUNDRA_TRUCK && isTundraTruckContentVisible()) {
                broadcastInfo("Tundra Truck content visible after strip seek missed the tab");
                return EventMenuOpenResult.REACHED;
            }
            if (!search.complete()) {
                broadcastInfo("Event tab search did not cover the whole strip: " + event);
                return EventMenuOpenResult.SEARCH_INCOMPLETE;
            }
            if (!EventTabStrip.isVisible(emu.captureScreen(device))) {
                broadcastInfo("Events strip was no longer visible after searching for " + event);
                return EventMenuOpenResult.SEARCH_INCOMPLETE;
            }
            broadcastInfo("Event tab not present: " + event);
            return EventMenuOpenResult.TAB_ABSENT;
        }

        taps.tapInside(tab);
        interruptibleWait(1000);
        broadcastInfo("Reached " + event.name());
        return EventMenuOpenResult.REACHED;
    }

    private boolean isTundraTruckContentVisible() {
        try {
            String myTruck = emu.readText(device, new PointData(40, 240), new PointData(360, 330));
            String departures = emu.readText(device, new PointData(180, 1125), new PointData(560, 1200));
            return tundraTruckContentText(myTruck, departures);
        } catch (Exception ignored) {
            return false;
        }
    }

    static boolean tundraTruckContentText(String myTruckText, String departuresText) {
        String tab = myTruckText == null ? "" : myTruckText.toLowerCase(java.util.Locale.ROOT);
        String dep = departuresText == null ? "" : departuresText.toLowerCase(java.util.Locale.ROOT);
        return tab.contains("my truck")
                || dep.contains("remaining departures")
                || dep.contains("departures");
    }

    static boolean looksLikeWrongEventsPanel(String headerText) {
        if (headerText == null || headerText.isBlank()) {
            return false;
        }
        String normalized = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("topup")
                || normalized.contains("deals")
                || normalized.contains("alliance")
                || normalized.contains("backpack")
                || normalized.contains("heroes");
    }

    private String readPanelHeaderText() {
        try {
            String header = emu.readText(device, new PointData(70, 0), new PointData(500, 80));
            return header == null ? "" : header.trim();
        } catch (Exception ignored) {
            return "";
        }
    }

    private boolean isEventsPanelOpen() {
        return panelHeaderContains("event");
    }

    private boolean isTopUpCenterOpen() {
        return panelHeaderContains("topup") || panelHeaderContains("top-up") || panelHeaderContains("top up");
    }

    private boolean panelHeaderContains(String needle) {
        if (needle == null || needle.isBlank()) {
            return false;
        }
        return headerTextContains(readPanelHeaderText(), needle);
    }

    static boolean headerTextContains(String headerText, String needle) {
        if (headerText == null || headerText.isBlank() || needle == null || needle.isBlank()) {
            return false;
        }
        String normalizedHeader = headerText.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        String normalizedNeedle = needle.toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]", "");
        return !normalizedNeedle.isEmpty() && normalizedHeader.contains(normalizedNeedle);
    }

    private HorizontalStripSeeker.Result seekEventTabAcrossStrip(EventMenu event, TemplatesEnum template) {
        HorizontalStripSeeker.Config config = new HorizontalStripSeeker.Config(
                EVENT_TAB_STRIP_AREA,
                EVENT_TAB_LEFT_FROM,
                EVENT_TAB_LEFT_TO,
                EVENT_TAB_RIGHT_FROM,
                EVENT_TAB_RIGHT_TO,
                EVENT_TAB_SWIPE_DURATION_MS,
                EVENT_TAB_SETTLE_MS,
                EVENT_TAB_EDGE_STABLE_CONFIRMATIONS,
                EVENT_TAB_MAX_SWIPES_PER_DIRECTION);
        return HorizontalStripSeeker.seek(
                stripSeekHost("Event tab"),
                config,
                EventTabStrip.INSTANCE,
                "Event tab",
                () -> locateEventTab(event, template));
    }

    private HorizontalStripSeeker.Host stripSeekHost(String label) {
        return new HorizontalStripSeeker.Host() {
            @Override
            public RawImageData captureStrip() {
                try {
                    return emu.captureScreen(device);
                } catch (RuntimeException ex) {
                    broadcastDebug(label + " strip capture unavailable: " + ex.getMessage());
                    return null;
                }
            }

            @Override
            public void swipe(PointData from, PointData to, int durationMs) {
                emu.swipeScreen(device, from, to, durationMs);
            }

            @Override
            public void settle(long settleMs) {
                interruptibleWait(settleMs);
            }

            @Override
            public void debug(String message) {
                broadcastDebug(message);
            }
        };
    }

    private ImageSearchResultData locateEventTab(EventMenu event, TemplatesEnum template) {
        TemplateSearchHelper.SearchConfig headerStrip = TemplateSearchHelper.SearchConfig.builder()
                .withMaxAttempts(1)
                .withThreshold(90)
                .withCoordinates(EVENT_TAB_SEARCH_TOP_LEFT, EVENT_TAB_SEARCH_BOTTOM_RIGHT)
                .build();
        ImageSearchResultData tab = searcher.locatePattern(template, headerStrip);
        if (tab.isFound()) {
            return tab;
        }
        // Mobilization has a distinct unselected glyph; check it on every settled viewport.
        if (event == EventMenu.ALLIANCE_MOBILIZATION) {
            broadcastDebug("Trying unselected mobilization tab");
            return searcher.locatePattern(TemplatesEnum.ALLIANCE_MOBILIZATION_UNSELECTED_TAB, headerStrip);
        }
        // Tundra Truck tab art drifts; a second pass at 80 catches the strip icon
        // when King of Icefield (or another event) owns the body but the truck tab
        // is still on the strip.
        if (event == EventMenu.TUNDRA_TRUCK) {
            TemplateSearchHelper.SearchConfig relaxed = TemplateSearchHelper.SearchConfig.builder()
                    .withMaxAttempts(1)
                    .withThreshold(80)
                    .withCoordinates(EVENT_TAB_SEARCH_TOP_LEFT, EVENT_TAB_SEARCH_BOTTOM_RIGHT)
                    .build();
            return searcher.locatePattern(template, relaxed);
        }
        return tab;
    }

    public void clearEventTabSelection() {
        taps.tapInside(new AreaData(new PointData(529, 27), new PointData(635, 63)), 5, 300);
        interruptibleWait(300);
    }

    // ── screen location ──────────────────────────────────────────────

    public void ensureCorrectScreenLocation(LaunchPoint target) {
        ensureCorrectScreenLocation(target, () -> {});
    }

    /**
     * The Marching list or the Overview panel can still cover a confirmed map, so clear
     * them before the caller uses a side button.
     */
    private LaunchPoint finishOnMap(LaunchPoint location) {
        sidebar.clearMapOverlays();
        return location;
    }

    // Some event dialogs leave the Home anchor visible, so this runs before that check.
    private void raiseEventDialogBlockerIfPresent() {
        RawImageData frame = SettledFrameScope.currentOrCapture(emu, device);
        EventDialogBlocker.detect(frame).ifPresent(kind -> {
            ProfileCooldownException blocker = EventDialogBlocker.blocker(kind, frame, profile);
            broadcastWarn(blocker.getMessage() + "; kind=" + kind.key()
                    + ", retryAt=" + blocker.getRetryAt()
                    + ", snapshot=" + (blocker.getEvidencePath().isEmpty() ? "unavailable" : blocker.getEvidencePath()));
            throw blocker;
        });
    }

    /** Allows task-owned recovery to yield before every navigation action. */
    public LaunchPoint ensureCorrectScreenLocation(LaunchPoint target, Runnable checkpoint) {
        broadcastDebug("Locating screen - need " + target);
        int budget = 10;
        int pass = 1;
        while (pass <= budget) {
            checkpoint.run();
            // Logged-in-elsewhere Tips (Contact Us / Reconnect). Never tap Reconnect.
            if (searcher.locatePattern(TemplatesEnum.GAME_HOME_RECONNECT,
                    SearchConfigConstants.DEFAULT_SINGLE).isFound()) {
                raiseLoggedInElsewhereFromNavigation();
            }
            raiseEventDialogBlockerIfPresent();

            boolean atHome = searcher.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                    SearchConfigConstants.DEFAULT_SINGLE).isFound();
            boolean atWorld = !atHome && searcher.locatePattern(TemplatesEnum.GAME_HOME_WORLD,
                    SearchConfigConstants.DEFAULT_SINGLE).isFound();

            checkpoint.run();
            // check if already at desired location
            if (target == LaunchPoint.ANY && (atHome || atWorld)) {
                return finishOnMap(atHome ? LaunchPoint.HOME : LaunchPoint.WORLD);
            }
            if (target == LaunchPoint.HOME && atHome) return finishOnMap(LaunchPoint.HOME);
            if (target == LaunchPoint.WORLD && atWorld) return finishOnMap(LaunchPoint.WORLD);

            // try to navigate to desired location
            if (target == LaunchPoint.HOME && atWorld) {
                ImageSearchResultData w = searcher.locatePattern(TemplatesEnum.GAME_HOME_WORLD,
                        SearchConfigConstants.DEFAULT_SINGLE);
                if (w.isFound() && isStableScreenAnchorFlow(TemplatesEnum.GAME_HOME_WORLD)) {
                    checkpoint.run();
                    taps.tapInside(w);
                    if (awaitMapToggle(TemplatesEnum.GAME_HOME_FURNACE, TemplatesEnum.GAME_HOME_WORLD, checkpoint)) {
                        return finishOnMap(target);
                    }
                }
            } else if (target == LaunchPoint.WORLD && atHome) {
                ImageSearchResultData h = searcher.locatePattern(TemplatesEnum.GAME_HOME_FURNACE,
                        SearchConfigConstants.DEFAULT_SINGLE);
                if (h.isFound() && isStableScreenAnchorFlow(TemplatesEnum.GAME_HOME_FURNACE)) {
                    checkpoint.run();
                    taps.tapInside(h);
                    if (awaitMapToggle(TemplatesEnum.GAME_HOME_WORLD, TemplatesEnum.GAME_HOME_FURNACE, checkpoint)) {
                        return finishOnMap(target);
                    }
                }
            }

            // unknown screen - leave Fishing before Back; Back only toggles Pause
            if (!atHome && !atWorld) {
                if (tryExitOpenFishingMinigame()) {
                    broadcastInfo("Left an open Fishing minigame with Pause then Exit");
                    interruptibleWait(500);
                    pass++;
                    continue;
                }
                broadcastDebug("Unknown screen - back (" + pass + "/" + budget + ")");
                checkpoint.run();
                emu.pressBack(device);
                interruptibleWait(300);
                dismissQuitGameDialogIfPresent();
            }
            pass++;
        }
        throw new HomeNotFoundException("Home not found after " + budget + " attempts");
    }

    /**
     * Back on a bare screen raises the game's "Quit game?" confirmation. DelayedTask.pressBack()
     * and this recovery loop both reuse this check after every Back.
     *
     * @return {@code true} when Cancel was tapped because the dialog was present
     */
    public boolean dismissQuitGameDialogIfPresent() {
        return QuitDialogGuard.dismissIfPresent(emu, device);
    }

    private boolean awaitMapToggle(TemplatesEnum destination, TemplatesEnum origin, Runnable checkpoint) {
        return MapToggleTransition.await(
                () -> searcher.locatePattern(destination, SearchConfigConstants.DEFAULT_SINGLE).isFound(),
                () -> searcher.locatePattern(origin, SearchConfigConstants.DEFAULT_SINGLE).isFound(),
                this::interruptibleWait, checkpoint);
    }

    // Require one immediate re-check before tapping a home/world anchor to reduce transient mis-taps.
    private boolean isStableScreenAnchorFlow(TemplatesEnum anchorTemplate) {
        interruptibleWait(120);
        return searcher.locatePattern(anchorTemplate, SearchConfigConstants.DEFAULT_SINGLE).isFound();
    }

    private boolean tryExitOpenFishingMinigame() {
        return FishingMinigameExit.tryExit(new FishingMinigameExit.Host() {
            @Override
            public ImageSearchResultData locate(TemplatesEnum template, AreaData area) {
                return searcher.locatePattern(template, TemplateSearchHelper.SearchConfig.builder()
                        .withArea(area)
                        .withThreshold(90)
                        .withMaxAttempts(1)
                        .withDelay(0)
                        .build());
            }

            @Override
            public void tap(ImageSearchResultData hit) {
                taps.tapInside(hit);
            }

            @Override
            public void waitMillis(long millis) {
                interruptibleWait(millis);
            }
        });
    }

    // ── logging shortcuts ────────────────────────────────────────────

    private void broadcastInfo(String msg) {
        log.info(accountName + " - " + msg);
        logs.emit(TpMessageSeverityEnum.INFO, "NavigationHelper", accountName, msg);
    }

    void broadcastWarn(String msg) {
        log.warn(accountName + " - " + msg);
        logs.emit(TpMessageSeverityEnum.WARNING, "NavigationHelper", accountName, msg);
    }

    private void broadcastDebug(String msg) {
        log.debug(accountName + " - " + msg);
        logs.emit(TpMessageSeverityEnum.DEBUG, "NavigationHelper", accountName, msg);
    }

    private void interruptibleWait(long ms) {
        try { Thread.sleep(ms); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private enum ScreenState { HOME, WORLD, RECONNECT, UNKNOWN }
    public enum AllianceMenu { WAR, CHESTS, TERRITORY, SHOP, TECH, HELP, TRIUMPH }
    public enum EventMenu { HERO_MISSION, MERCENARY, ALLIANCE_CHAMPIONSHIP, ALLIANCE_MOBILIZATION, TUNDRA_TRUCK }
    public enum DealsTarget { BANK, JOURNEY_OF_LIGHT }
    public enum BuildingDestination {
        BAKERY("Bakery", CommonGameAreas.SURVIVOR_STATUS_BAKERY_ENTRY,
                CommonGameAreas.SURVIVOR_STATUS_BAKERY_GO,
                CommonGameAreas.SURVIVOR_STATUS_BAKERY_UNFOCUS),
        FARM("Farm", CommonGameAreas.SURVIVOR_STATUS_FARM_ENTRY,
                CommonGameAreas.SURVIVOR_STATUS_FARM_GO,
                CommonGameAreas.SURVIVOR_STATUS_FARM_UNFOCUS);

        private final String displayName;
        private final AreaData entryArea;
        private final AreaData goArea;
        private final AreaData unfocusArea;

        BuildingDestination(String displayName, AreaData entryArea, AreaData goArea,
                            AreaData unfocusArea) {
            this.displayName = displayName;
            this.entryArea = entryArea;
            this.goArea = goArea;
            this.unfocusArea = unfocusArea;
        }

        public String displayName() {
            return displayName;
        }

        AreaData entryArea() {
            return entryArea;
        }

        AreaData goArea() {
            return goArea;
        }

        AreaData unfocusArea() {
            return unfocusArea;
        }
    }

    private void raiseLoggedInElsewhereFromNavigation() {
        String body = "";
        try {
            body = emu.readText(device, new PointData(110, 530), new PointData(610, 760),
                    CommonOCRSettings.BUTTON_LABEL_SETTINGS, true);
        } catch (Exception ignored) {
            // Pattern already matched Reconnect; OCR is supporting only.
        }
        if (!body.isBlank() && !LoggedInElsewhereClassifier.matchesBody(body)) {
            String buttons = "";
            try {
                buttons = emu.readText(device, new PointData(80, 760), new PointData(640, 920),
                        CommonOCRSettings.BUTTON_LABEL_SETTINGS, true);
            } catch (Exception ignored) {
                // fall through
            }
            if (!LoggedInElsewhereClassifier.matchesContactUsButtons(buttons)) {
                throw new ProfileInReconnectStateException(accountName + " in reconnect state");
            }
        }
        java.time.LocalDateTime retryAt = LoggedInElsewherePolicy.retryAt(profile);
        boolean leaveEmulator = LoggedInElsewherePolicy.leaveEmulatorAlone();
        log.warn("Account logged in elsewhere during navigation; leaveEmulatorAlone="
                + leaveEmulator + ", retryAt=" + retryAt);
        throw new LoggedInElsewhereException(
                "Account logged in on another device; leaving this session alone until " + retryAt,
                retryAt,
                leaveEmulator);
    }

    public enum DealsDestinationResult { REACHED, PANEL_CLOSED, TAB_ABSENT }

    /** SEARCH_INCOMPLETE means the strip walk stopped early, so the tab may still exist. */
    public enum EventMenuOpenResult { REACHED, PANEL_CLOSED, TAB_ABSENT, SEARCH_INCOMPLETE }
}
