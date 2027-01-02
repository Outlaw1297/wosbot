package dev.frostguard.engine.helper;

import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.function.Predicate;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.calibration.AdaptiveCalibrationEngine;
import dev.frostguard.engine.calibration.TransitionCategory;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.input.TapInteractionService;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.nav.SidebarDestination;
import dev.frostguard.engine.nav.SidebarFrameClassifier;
import dev.frostguard.engine.nav.SidebarHideCompletedBox;
import dev.frostguard.engine.nav.SidebarRowAction;
import dev.frostguard.engine.nav.SidebarRowLookup;
import dev.frostguard.engine.nav.SidebarSection;
import dev.frostguard.engine.nav.SidebarViewportChangeDetector;
import dev.frostguard.engine.nav.SearchConfigConstants;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.logging.ProfileContextLogger;

/** State-verified navigation through the City, Wilderness, and Daily sidebar. */
public final class SidebarNavigator {

    private static final int SECTION_SETTLE_MS = 400;
    static final int TRANSITION_POLL_MS = 200;
    static final int TRANSITION_POLL_CHECKS = 9;
    static final int MAX_TRIGGER_TAPS = 2;
    static final int SIDEBAR_OPEN_SETTLE_MS = 2_000;
    static final int SCROLL_SETTLE_MS = 2_000;
    static final int SCROLL_DISTANCE_PX = 120;

    static PointData scrollTowardTopFrom() {
        return ScrollDirection.TOWARD_TOP.from();
    }

    static PointData scrollTowardTopTo() {
        return ScrollDirection.TOWARD_TOP.to();
    }
    private static final int SCROLL_DURATION_MS = 500;
    private static final int MAX_BOUNDARY_STEPS = 10;
    private static final int DESTINATION_SETTLE_MS = 2_000;
    private static final int ROW_ICON_THRESHOLD = 88;
    private static final int ROW_ACTION_THRESHOLD = 88;
    private static final int SAME_ROW_TOLERANCE = 8;
    private static final int ROW_ICON_X = 46;
    private static final int ARENA_TITLE_TO_ICON_Y = 15;
    private static final int GO_LEFT_OFFSET = 315;
    private static final int GO_RIGHT_OFFSET = 394;
    private static final int GO_HALF_HEIGHT = 30;
    private static final int MARCH_COLLAPSE_THRESHOLD = 88;
    private static final int MARCH_COLLAPSE_SETTLE_MS = 800;

    private final EmulatorController emu;
    private final String device;
    private final TapInteractionService taps;
    private final ScreenStateReader screenStates;
    private final Waiter transitionWaiter;
    private final ProfileContextLogger log;

    public SidebarNavigator(EmulatorController emu, String device, AccountDescriptor profile) {
        this.emu = emu;
        this.device = device;
        this.taps = TapInteractionService.forController(emu, device);
        this.screenStates = this::captureScreenState;
        this.transitionWaiter = this::interruptibleWait;
        this.log = new ProfileContextLogger(SidebarNavigator.class, profile);
    }

    public boolean openSection(SidebarSection target) {
        return openSectionInternal(target, true);
    }

    public boolean navigateTo(SidebarDestination destination) {
        ImageSearchResultData locatedRow = findRow(destination);
        if (locatedRow == null || !locatedRow.isFound()) {
            return false;
        }

        RawImageData actionFrame = emu.captureScreen(device);
        ImageSearchResultData rowIcon = locateRowIcon(destination, actionFrame);
        if (!rowIcon.isFound()) {
            log.info("Sidebar row moved before its action could be verified: " + destination);
            return false;
        }

        AreaData actionArea = rowActionAreaFor(rowIcon);
        ImageSearchResultData action = locateRowAction(destination, actionArea, actionFrame);
        if (action != null && action.isFound()) {
            log.info("Sidebar destination found: " + destination + " icon=" + rowIcon
                    + " action=" + action);
            taps.tapInside(action, 1, DESTINATION_SETTLE_MS);
        } else if (usesActionSlotWhenUnmatched(destination)) {
            log.info("Sidebar row has no Go or Claim control; tapping its action slot: "
                    + destination + " icon=" + rowIcon + " slot=" + actionArea);
            taps.tapInside(actionArea, 1, DESTINATION_SETTLE_MS);
        } else {
            log.info("Sidebar row found without an expected action: " + destination
                    + " icon=" + rowIcon + " actionArea=" + actionArea);
            return false;
        }

        TransitionObservation closed = awaitSection(Optional::isEmpty);
        if (closed.section().isEmpty()) {
            return true;
        }
        if (!closed.interrupted() && closed.section().orElse(null) == destination.section()
                && Arrays.asList(destination.actions()).contains(SidebarRowAction.GO)) {
            RawImageData frame = emu.captureScreen(device);
            if (frame != null && selectedSection(frame).isEmpty()) {
                return true;
            }
            ImageSearchResultData go = unchangedGoAction(destination, rowIcon, frame);
            if (go.isFound()) {
                log.info("Sidebar stayed open after tapping " + destination
                        + "; retrying its unchanged Go action once. action=" + go);
                taps.tapInside(go, 1, DESTINATION_SETTLE_MS);
                closed = awaitSection(Optional::isEmpty);
                if (closed.section().isEmpty()) {
                    return true;
                }
            }
        }
        log.warn("Sidebar stayed open after tapping destination " + destination
                + " observed=" + closed.section().map(Enum::name).orElse("unknown")
                + " checks=" + closed.checks());
        return false;
    }

    /** The Go action of the same row on a fresh frame, or a miss when the row or panel changed. */
    private ImageSearchResultData unchangedGoAction(SidebarDestination destination, ImageSearchResultData tapped,
                                                    RawImageData frame) {
        if (frame == null || selectedSection(frame).orElse(null) != destination.section()) {
            return ImageSearchResultData.miss();
        }
        ImageSearchResultData rowIcon = locateRowIcon(destination, frame);
        if (!sameRow(tapped, rowIcon)) {
            return ImageSearchResultData.miss();
        }
        AreaData area = rowActionAreaFor(rowIcon);
        // Trek Supplies' green check opens the trek screen, so an unchanged check is an ignored tap.
        if (destination == SidebarDestination.TUNDRA_TREK_SUPPLIES) {
            return locateRowAction(destination, area, frame);
        }
        for (TemplatesEnum template : SidebarRowAction.GO.templates()) {
            ImageSearchResultData go = emu.locatePattern(device, frame, template,
                    area.topLeft(), area.bottomRight(), ROW_ACTION_THRESHOLD);
            if (go.isFound()) {
                return go;
            }
        }
        return ImageSearchResultData.miss();
    }

    private static boolean sameRow(ImageSearchResultData before, ImageSearchResultData after) {
        return before.isFound() && after.isFound() && before.getPoint() != null && after.getPoint() != null
                && Math.abs(before.getPoint().getY() - after.getPoint().getY()) <= SAME_ROW_TOLERANCE;
    }

    /**
     * Troop-camp rows put a green check in the action slot. That check moves the
     * camera to the barracks. The blue Go arrow is absent on those rows, and the
     * left icon does not. Learn Skills keeps its arrow, and a badge on that arrow
     * can hide the Go template, so the same slot is tapped when the template misses.
     */
    static boolean usesActionSlotWhenUnmatched(SidebarDestination destination) {
        return destination == SidebarDestination.INFANTRY_CAMP
                || destination == SidebarDestination.LANCER_CAMP
                || destination == SidebarDestination.MARKSMAN_CAMP
                || destination == SidebarDestination.EXPERT_TRAINING;
    }

    /** Finds a row from its left icon in the current viewport and after every settled scroll. */
    public ImageSearchResultData findRow(SidebarDestination destination) {
        return findRowWithStatus(destination).rowIcon();
    }

    /** Distinguishes a failed sidebar transition from a completed scan with no matching row. */
    public SidebarRowLookup findRowWithStatus(SidebarDestination destination) {
        if (!openSection(destination.section())) {
            return SidebarRowLookup.sidebarUnavailable();
        }

        RawImageData frame = emu.captureScreen(device);
        if (frame == null || selectedSection(frame).orElse(null) != destination.section()) {
            log.warn("Sidebar state changed before scanning for " + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        ImageSearchResultData current = locateRowIcon(destination, frame);
        if (current.isFound()) {
            return SidebarRowLookup.fromRow(current);
        }

        ScrollScanResult bottomScan = scan(destination, ScrollDirection.TOWARD_BOTTOM, frame);
        if (!bottomScan.completed()) {
            log.warn("Sidebar scan did not complete on a verified " + destination.section()
                    + " section: " + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        if (bottomScan.rowIcon().isFound()) {
            return SidebarRowLookup.fromRow(bottomScan.rowIcon());
        }
        // The list may already be below the destination. Hiding completed rows
        // moves the remaining rows up, so a downward scan can reach the footer
        // without passing the icon. Walk back toward the top before calling it absent.
        ScrollScanResult topScan = scan(destination, ScrollDirection.TOWARD_TOP, bottomScan.frame());
        if (!topScan.completed()) {
            log.warn("Sidebar scan did not complete on a verified " + destination.section()
                    + " section: " + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        if (topScan.rowIcon().isFound()) {
            return SidebarRowLookup.fromRow(topScan.rowIcon());
        }
        if (destination == SidebarDestination.LIFE_ESSENCE) {
            return revealLifeEssenceByTogglingHideCompleted(topScan.frame(),
                    bottomScan.boundaryReached(), topScan.boundaryReached());
        }
        log.info("Sidebar destination unavailable after bounded icon scan: " + destination
                + " bottomBoundary=" + bottomScan.boundaryReached()
                + " topBoundary=" + topScan.boundaryReached());
        return SidebarRowLookup.fromRow(ImageSearchResultData.miss());
    }

    /**
     * Life Essence can sit above the starting viewport while completed rows are
     * hidden. Clearing the footer checkbox rebuilds that list. The checkbox is
     * turned back on before the row is accepted, so a mission that exists only
     * while the box is clear is still absent.
     */
    private SidebarRowLookup revealLifeEssenceByTogglingHideCompleted(RawImageData frame,
                                                                      boolean bottomBoundary,
                                                                      boolean topBoundary) {
        SidebarDestination destination = SidebarDestination.LIFE_ESSENCE;
        RawImageData footer = scrollToBoundary(destination, ScrollDirection.TOWARD_BOTTOM, frame);
        if (footer == null) {
            return SidebarRowLookup.sidebarUnavailable();
        }
        SidebarHideCompletedBox.Control box = SidebarHideCompletedBox.locate(
                ImageConverter.toBufferedImage(footer));
        if (box.state() != SidebarHideCompletedBox.State.CHECKED) {
            log.info("Sidebar destination unavailable after bounded icon scan: " + destination
                    + " bottomBoundary=" + bottomBoundary
                    + " topBoundary=" + topBoundary
                    + " hideCompleted=" + box.state());
            return SidebarRowLookup.fromRow(ImageSearchResultData.miss());
        }

        log.info("Hide after mission completion is checked and Life Essence is still absent. "
                + "Clearing it, then checking it again.");
        RawImageData cleared = tapHideCompleted(destination, box.center(),
                SidebarHideCompletedBox.State.CHECKED);
        if (cleared == null) {
            return SidebarRowLookup.sidebarUnavailable();
        }
        if (SidebarHideCompletedBox.locate(ImageConverter.toBufferedImage(cleared)).state()
                == SidebarHideCompletedBox.State.CHECKED) {
            log.info("Hide after mission completion stayed checked. Leaving it on.");
            return SidebarRowLookup.fromRow(ImageSearchResultData.miss());
        }

        ScrollScanResult whileClear = searchBothDirections(destination, cleared);
        if (!whileClear.completed()) {
            log.warn("Sidebar scan did not complete on a verified " + destination.section()
                    + " section: " + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        if (whileClear.rowIcon().isFound()) {
            log.info("Life Essence is visible while Hide after mission completion is clear. "
                    + "Checking the box again before using the row.");
        }
        RawImageData restored = checkHideCompletedAgain(destination, whileClear.frame());
        if (restored == null) {
            log.warn("Hide after mission completion could not be checked again after looking for "
                    + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        ScrollScanResult restoredScan = searchBothDirections(destination, restored);
        if (!restoredScan.completed()) {
            log.warn("Sidebar scan did not complete on a verified " + destination.section()
                    + " section: " + destination);
            return SidebarRowLookup.sidebarUnavailable();
        }
        if (restoredScan.rowIcon().isFound()) {
            log.info("Sidebar destination found after checking Hide after mission completion again: "
                    + destination + " icon=" + restoredScan.rowIcon());
            return SidebarRowLookup.fromRow(restoredScan.rowIcon());
        }
        log.info("Sidebar destination unavailable after checking Hide after mission completion again: "
                + destination);
        return SidebarRowLookup.fromRow(ImageSearchResultData.miss());
    }

    private RawImageData checkHideCompletedAgain(SidebarDestination destination, RawImageData from) {
        RawImageData footer = scrollToBoundary(destination, ScrollDirection.TOWARD_BOTTOM, from);
        if (footer == null) {
            return null;
        }
        SidebarHideCompletedBox.Control box = SidebarHideCompletedBox.locate(
                ImageConverter.toBufferedImage(footer));
        if (box.state() == SidebarHideCompletedBox.State.CHECKED) {
            log.info("Hide after mission completion is already checked.");
            return footer;
        }
        if (box.state() != SidebarHideCompletedBox.State.UNCHECKED) {
            return null;
        }
        log.info("Checking Hide after mission completion again.");
        RawImageData checked = tapHideCompleted(destination, box.center(),
                SidebarHideCompletedBox.State.UNCHECKED);
        if (checked == null) {
            return null;
        }
        if (SidebarHideCompletedBox.locate(ImageConverter.toBufferedImage(checked)).state()
                == SidebarHideCompletedBox.State.CHECKED) {
            return checked;
        }
        return null;
    }

    private RawImageData tapHideCompleted(SidebarDestination destination, PointData center,
                                          SidebarHideCompletedBox.State unchanged) {
        taps.tapNear(center, 3);
        if (!interruptibleWait(SCROLL_SETTLE_MS)) {
            return null;
        }
        RawImageData frame = emu.captureScreen(device);
        if (frame == null || selectedSection(frame).orElse(null) != destination.section()) {
            log.warn("Sidebar state changed after toggling Hide after mission completion: "
                    + destination);
            return null;
        }
        SidebarHideCompletedBox.Control box = SidebarHideCompletedBox.locate(
                ImageConverter.toBufferedImage(frame));
        if (box.state() != unchanged || box.center() == null || !sameControl(center, box.center())) {
            return frame;
        }
        taps.tapNear(box.center(), 3);
        if (!interruptibleWait(SCROLL_SETTLE_MS)) {
            return null;
        }
        frame = emu.captureScreen(device);
        if (frame == null || selectedSection(frame).orElse(null) != destination.section()) {
            log.warn("Sidebar state changed after toggling Hide after mission completion: "
                    + destination);
            return null;
        }
        return frame;
    }

    private static boolean sameControl(PointData first, PointData second) {
        return Math.abs(first.getX() - second.getX()) <= 8
                && Math.abs(first.getY() - second.getY()) <= 8;
    }

    private ScrollScanResult searchBothDirections(SidebarDestination destination, RawImageData frame) {
        if (frame == null || selectedSection(frame).orElse(null) != destination.section()) {
            return new ScrollScanResult(ImageSearchResultData.miss(), frame, false, false);
        }
        ImageSearchResultData current = locateRowIcon(destination, frame);
        if (current.isFound()) {
            return new ScrollScanResult(current, frame, false, true);
        }
        ScrollScanResult bottomScan = scan(destination, ScrollDirection.TOWARD_BOTTOM, frame);
        if (!bottomScan.completed() || bottomScan.rowIcon().isFound()) {
            return bottomScan;
        }
        return scan(destination, ScrollDirection.TOWARD_TOP, bottomScan.frame());
    }

    private RawImageData scrollToBoundary(SidebarDestination destination, ScrollDirection direction,
                                          RawImageData initialFrame) {
        RawImageData before = initialFrame;
        for (int step = 1; step <= MAX_BOUNDARY_STEPS; step++) {
            RawImageData after = scrollAndCapture(direction);
            if (after == null || selectedSection(after).orElse(null) != destination.section()) {
                log.warn("Sidebar state changed while moving toward the list boundary: "
                        + destination + " direction=" + direction + " step=" + step);
                return null;
            }
            boolean changed = SidebarViewportChangeDetector.materiallyChanged(
                    ImageConverter.toBufferedImage(before), ImageConverter.toBufferedImage(after));
            if (!changed) {
                return after;
            }
            before = after;
        }
        log.info("Sidebar list did not settle at its boundary: " + destination
                + " direction=" + direction);
        return null;
    }

    public boolean close() {
        if (selectedSection().isEmpty()) {
            return true;
        }
        taps.tapInside(CommonGameAreas.LEFT_MENU_CLOSE, 1, SECTION_SETTLE_MS);
        boolean closed = selectedSection().isEmpty();
        if (!closed) {
            log.warn("Sidebar close control did not close the panel");
        }
        return closed;
    }

    private boolean openSectionInternal(SidebarSection target, boolean mayReopen) {
        ScreenState initialState = screenStates.read();
        Optional<SidebarSection> current = initialState.section();

        if (current.isEmpty()) {
            if (!initialState.rootScreen()) {
                // Mid-animation frames after Back/furnace leave can hide Home/World
                // briefly even though ensureCorrectScreenLocation already passed.
                OverviewPanel.closeIfOpen(emu, device);
                ScreenState settled = awaitRootAnchor();
                current = settled.section();
                if (current.isEmpty() && !settled.rootScreen()) {
                    log.warn("Refusing to tap the sidebar trigger without a Home or World anchor");
                    return false;
                }
            }
            if (current.isEmpty()) {
                // Expanded World marches can cover the handle with Add March Queue. Collapse and
                // require a clear root observation before any trigger tap (upstream PR #447).
                if (!ensureMarchPanelClearForSidebarTrigger()) {
                    return false;
                }
                int triggerTaps = 0;
                boolean overviewRetryUsed = false;
                while (current.isEmpty() && triggerTaps < MAX_TRIGGER_TAPS) {
                    RawImageData before = emu.captureScreen(device);
                    if (OverviewPanel.closeIfOpen(emu, device, before)) {
                        before = emu.captureScreen(device);
                        if (before == null || OverviewPanel.isOpen(emu, device, before)) {
                            log.warn("Overview panel stayed open; refusing a covered sidebar trigger");
                            return false;
                        }
                    }
                    if (locateCollapseCaret(before).isFound()) {
                        log.warn("World march panel reappeared; refusing an obstructed sidebar trigger");
                        return false;
                    }
                    triggerTaps++;
                    log.debug("Sidebar closed/unknown; trigger tap " + triggerTaps + "/" + MAX_TRIGGER_TAPS
                            + " before selecting " + target);
                    taps.tapInside(CommonGameAreas.LEFT_MENU_TRIGGER, 1, SIDEBAR_OPEN_SETTLE_MS);

                    TransitionObservation observation = awaitSection(Optional::isPresent);
                    current = observation.section();
                    if (current.isPresent()) {
                        if (observation.checks() > 1 || triggerTaps > 1) {
                            log.debug("Sidebar open confirmed after triggerTaps=" + triggerTaps
                                    + " checks=" + observation.checks()
                                    + " observed=" + current.orElseThrow());
                        }
                        break;
                    }

                    if (!observation.interrupted() && OverviewPanel.closeIfOpen(emu, device)
                            && !overviewRetryUsed) {
                        // The covered tap never reached the handle.
                        overviewRetryUsed = true;
                        triggerTaps--;
                    }
                    ScreenState retryState = screenStates.read();
                    current = retryState.section();
                    if (current.isPresent()) {
                        log.debug("Sidebar open confirmed on retry verification without another trigger: observed="
                                + current.orElseThrow());
                        break;
                    }
                    boolean rootScreen = retryState.rootScreen();
                    if (!shouldRetryTrigger(triggerTaps, observation, current, rootScreen)) {
                        log.warn("Sidebar open not confirmed: triggerTaps=" + triggerTaps + "/"
                                + MAX_TRIGGER_TAPS + " checks=" + observation.checks()
                                + " interrupted=" + observation.interrupted()
                                + " observed=closed/unknown rootScreen=" + rootScreen);
                        return false;
                    }
                    log.debug("Sidebar still closed/unknown on a verified root screen after checks="
                            + observation.checks() + "; retrying the trigger once");
                }
            }
        }

        if (current.orElse(null) != target) {
            for (int tabAttempt = 1; tabAttempt <= 2; tabAttempt++) {
                taps.tapInside(CommonGameAreas.sidebarTab(target), 1, SECTION_SETTLE_MS);
                TransitionObservation observation = awaitSection(section -> section.orElse(null) == target);
                current = observation.section();
                if (current.orElse(null) == target) {
                    if (observation.checks() > 1 || tabAttempt > 1) {
                        log.debug("Sidebar section transition recovered after attempt=" + tabAttempt
                                + " checks=" + observation.checks() + " requested=" + target);
                    }
                    break;
                }
                if (tabAttempt == 1 && current.isPresent()) {
                    log.debug("Sidebar remained on " + current.get() + " after first tap for "
                            + target + "; retrying tab tap once");
                    continue;
                }
                if (mayReopen && !observation.interrupted() && current.isEmpty()) {
                    OverviewPanel.closeIfOpen(emu, device);
                    ScreenState lost = screenStates.read();
                    if (shouldReopen(lost)) {
                        log.info("Sidebar closed while selecting " + target + "; reopening it once.");
                        return openSectionInternal(target, false);
                    }
                }
                log.warn("Sidebar section selection failed: requested=" + target
                        + " observed=" + current.map(Enum::name).orElse("closed/unknown")
                        + " checks=" + observation.checks());
                return false;
            }
        }

        log.debug("Sidebar section ready without assuming a scroll origin: " + target);
        return true;
    }

    /** Action slot to the right of a located sidebar row icon (Go / Claim). */
    public static AreaData rowActionAreaFor(ImageSearchResultData rowIcon) {
        PointData center = rowIcon.getPoint();
        if (center == null) {
            throw new IllegalArgumentException("A located row icon is required");
        }
        int top = Math.max(CommonGameAreas.SIDEBAR_CONTENT.topLeft().getY(), center.getY() - GO_HALF_HEIGHT);
        int bottom = Math.min(CommonGameAreas.SIDEBAR_CONTENT.bottomRight().getY(), center.getY() + GO_HALF_HEIGHT);
        return new AreaData(
                new PointData(center.getX() + GO_LEFT_OFFSET, top),
                new PointData(center.getX() + GO_RIGHT_OFFSET, bottom));
    }

    public static AreaData goButtonFor(ImageSearchResultData rowIcon) {
        return rowActionAreaFor(rowIcon);
    }

    private ScrollScanResult scan(SidebarDestination destination, ScrollDirection direction,
                                  RawImageData initialFrame) {
        RawImageData before = initialFrame;
        for (int step = 1; step <= MAX_BOUNDARY_STEPS; step++) {
            RawImageData after = scrollAndCapture(direction);
            if (after == null || selectedSection(after).orElse(null) != destination.section()) {
                log.warn("Sidebar state changed while scanning for " + destination
                        + " direction=" + direction + " step=" + step);
                return new ScrollScanResult(ImageSearchResultData.miss(), before, false, false);
            }

            ImageSearchResultData rowIcon = locateRowIcon(destination, after);
            boolean changed = SidebarViewportChangeDetector.materiallyChanged(
                    ImageConverter.toBufferedImage(before), ImageConverter.toBufferedImage(after));
            log.debug("Sidebar icon scan: destination=" + destination + " direction=" + direction
                    + " step=" + step + "/" + MAX_BOUNDARY_STEPS
                    + " changed=" + changed + " found=" + rowIcon.isFound());
            if (rowIcon.isFound()) {
                return new ScrollScanResult(rowIcon, after, false, true);
            }
            if (!changed) {
                return new ScrollScanResult(ImageSearchResultData.miss(), after, true, true);
            }
            before = after;
        }
        return new ScrollScanResult(ImageSearchResultData.miss(), before, false, true);
    }

    private RawImageData scrollAndCapture(ScrollDirection direction) {
        emu.swipeScreen(device, direction.from(), direction.to(), SCROLL_DURATION_MS);
        if (!interruptibleWait(SCROLL_SETTLE_MS)) {
            return null;
        }
        return emu.captureScreen(device);
    }

    /** Clears the Overview panel, Task List, and an expanded Marching list, sharing one capture. */
    public void clearMapOverlays() {
        RawImageData frame = emu.captureScreen(device);
        if (frame != null && OverviewPanel.closeIfOpen(emu, device, frame)) {
            frame = emu.captureScreen(device);
        }
        if (TaskListPanel.closeIfOpen(emu, device)) {
            frame = emu.captureScreen(device);
        }
        collapseExpandedMarchPanel(frame);
    }

    /**
     * An expanded World Marching list covers the left-side buttons. Collapse it
     * through the header caret before any of those buttons is used.
     */
    public void collapseExpandedMarchPanelIfPresent() {
        collapseExpandedMarchPanel(emu.captureScreen(device));
    }

    private void collapseExpandedMarchPanel(RawImageData first) {
        for (int attempt = 1; attempt <= 2; attempt++) {
            RawImageData frame = attempt == 1 ? first : emu.captureScreen(device);
            if (frame == null) {
                return;
            }
            ImageSearchResultData caret = locateCollapseCaret(frame);
            if (!caret.isFound()) {
                return;
            }
            log.info("Expanded Marching panel covers the left-side buttons. Collapsing it. caret="
                    + caret);
            taps.tapInside(caret, 1, MARCH_COLLAPSE_SETTLE_MS);
        }
        log.info("Marching panel was still expanded after two collapse taps");
    }

    /**
     * Collapse an obstructing World march panel and require two consecutive clear root
     * observations before the sidebar handle is tapped. Returns false when collapse cannot
     * be confirmed, so the caller never taps Add March Queue by mistake.
     */
    private boolean ensureMarchPanelClearForSidebarTrigger() {
        RawImageData frame = emu.captureScreen(device);
        if (frame == null) {
            return false;
        }
        ImageSearchResultData caret = locateCollapseCaret(frame);
        if (!caret.isFound()) {
            return true;
        }
        log.info("Expanded World march panel detected; collapsing before opening the sidebar. caret="
                + caret);
        taps.tapInside(caret, 1, MARCH_COLLAPSE_SETTLE_MS);
        int consecutiveClear = 0;
        for (int check = 1; check <= TRANSITION_POLL_CHECKS; check++) {
            if (Thread.currentThread().isInterrupted()) {
                return false;
            }
            ScreenState observed = screenStates.read();
            boolean ready = observed.section().isPresent()
                    || (observed.rootScreen()
                    && !locateCollapseCaret(emu.captureScreen(device)).isFound());
            consecutiveClear = ready ? consecutiveClear + 1 : 0;
            if (consecutiveClear >= 2) {
                return true;
            }
            if (check < TRANSITION_POLL_CHECKS && !interruptibleWait(TRANSITION_POLL_MS)) {
                return false;
            }
        }
        log.warn("World march panel collapse was not confirmed; no sidebar trigger sent");
        return false;
    }

    /**
     * The expanded list can sit higher than the original header box, and the
     * current caret does not match the older template. Search the left strip
     * for either caret and only tap a detected one.
     */
    private ImageSearchResultData locateCollapseCaret(RawImageData frame) {
        PointData topLeft = new PointData(0, 160);
        PointData bottomRight = new PointData(120, 620);
        for (TemplatesEnum template : new TemplatesEnum[] {
                TemplatesEnum.MARCHES_AREA_COLLAPSE_CARET_CURRENT,
                TemplatesEnum.MARCHES_AREA_COLLAPSE_CARET }) {
            ImageSearchResultData caret = emu.locatePattern(
                    device, frame, template, topLeft, bottomRight, MARCH_COLLAPSE_THRESHOLD);
            if (caret.isFound()) {
                return caret;
            }
        }
        return ImageSearchResultData.miss();
    }

    private ImageSearchResultData locateRowIcon(SidebarDestination destination, RawImageData frame) {
        return locateRowIcon(destination, new FurnacePanelDetector.Matcher() {
            @Override
            public ImageSearchResultData locate(TemplatesEnum template, AreaData area, int threshold) {
                return emu.locatePattern(device, frame, template, area.topLeft(), area.bottomRight(), threshold);
            }

            @Override
            public List<ImageSearchResultData> locateAll(TemplatesEnum template, AreaData area,
                    int threshold) {
                return emu.locateAllPatterns(device, frame, template, area.topLeft(), area.bottomRight(),
                        threshold, 5);
            }
        });
    }

    static ImageSearchResultData locateRowIcon(SidebarDestination destination, FurnacePanelDetector.Matcher matcher) {
        ImageSearchResultData icon = ImageSearchResultData.miss();
        for (TemplatesEnum template : destination.rowIcons()) {
            if (destination == SidebarDestination.RESEARCH_CENTER) {
                icon = uppermost(matcher.locateAll(template, CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN,
                        ROW_ICON_THRESHOLD));
            } else {
                icon = matcher.locate(template, CommonGameAreas.SIDEBAR_ROW_ICON_COLUMN, ROW_ICON_THRESHOLD);
            }
            if (icon.isFound()) {
                return icon;
            }
        }
        if (destination == SidebarDestination.ARENA) {
            // The row title stayed fixed through every icon redesign.
            ImageSearchResultData title = matcher.locate(TemplatesEnum.SIDEBAR_DAILY_ARENA_TITLE,
                    CommonGameAreas.SIDEBAR_ARENA_TITLE_COLUMN, ROW_ICON_THRESHOLD);
            if (title.isFound()) {
                int y = title.getPoint().getY() + ARENA_TITLE_TO_ICON_Y;
                if (y <= CommonGameAreas.SIDEBAR_CONTENT.bottomRight().getY()) {
                    return ImageSearchResultData.hit(ROW_ICON_X, y, title.getMatchScore());
                }
            }
        }
        return icon;
    }

    /** Research Center is the upper of the two rows that share its icon; War Academy is the lower one. */
    static ImageSearchResultData uppermost(List<ImageSearchResultData> hits) {
        ImageSearchResultData chosen = ImageSearchResultData.miss();
        if (hits == null) {
            return chosen;
        }
        for (ImageSearchResultData hit : hits) {
            if (hit == null || !hit.isFound() || hit.getPoint() == null) {
                continue;
            }
            if (!chosen.isFound() || hit.getPoint().getY() < chosen.getPoint().getY()) {
                chosen = hit;
            }
        }
        return chosen;
    }

    private ImageSearchResultData locateRowAction(SidebarDestination destination, AreaData area,
                                                  RawImageData frame) {
        for (SidebarRowAction action : destination.actions()) {
            for (TemplatesEnum template : action.templates()) {
                ImageSearchResultData result = emu.locatePattern(device, frame, template,
                        area.topLeft(), area.bottomRight(), ROW_ACTION_THRESHOLD);
                if (result.isFound()) {
                    return result;
                }
            }
        }
        return ImageSearchResultData.miss();
    }

    private ScreenState captureScreenState() {
        RawImageData frame = emu.captureScreen(device);
        Optional<SidebarSection> section = selectedSection(frame);
        return new ScreenState(section, section.isEmpty() && isRootScreen(frame));
    }

    private boolean isRootScreen(RawImageData frame) {
        double threshold = SearchConfigConstants.DEFAULT_SINGLE.getThreshold();
        return emu.locatePattern(device, frame, TemplatesEnum.GAME_HOME_FURNACE, threshold).isFound()
                || emu.locatePattern(device, frame, TemplatesEnum.GAME_HOME_WORLD, threshold).isFound();
    }

    Optional<SidebarSection> selectedSection() {
        return selectedSection(emu.captureScreen(device));
    }

    private Optional<SidebarSection> selectedSection(RawImageData frame) {
        return SidebarFrameClassifier.selectedSection(ImageConverter.toBufferedImage(frame));
    }

    /**
     * Polls briefly for Home/World or an already-open sidebar after an overlay
     * leave. Returns the last observed screen state.
     */
    private ScreenState awaitRootAnchor() {
        ScreenState state = screenStates.read();
        for (int check = 1; check <= TRANSITION_POLL_CHECKS; check++) {
            if (state.section().isPresent() || state.rootScreen()) {
                return state;
            }
            if (check == TRANSITION_POLL_CHECKS || !transitionWaiter.waitFor(TRANSITION_POLL_MS)) {
                return state;
            }
            state = screenStates.read();
        }
        return state;
    }

    private TransitionObservation awaitSection(Predicate<Optional<SidebarSection>> accepted) {
        AdaptiveCalibrationEngine calibration = AdaptiveCalibrationEngine.obtain();
        long startNs = System.nanoTime();
        Optional<SidebarSection> observed = Optional.empty();
        for (int check = 1; check <= TRANSITION_POLL_CHECKS; check++) {
            long attemptStartNs = System.nanoTime();
            observed = selectedSection();
            boolean matched = accepted.test(observed);
            if (matched || check == TRANSITION_POLL_CHECKS) {
                long totalMs = (System.nanoTime() - startNs) / 1_000_000L;
                calibration.recordVerification(device, TransitionCategory.SIDEBAR_OPEN, totalMs, check, matched);
                return new TransitionObservation(observed, check, false);
            }
            long attemptElapsedMs = (System.nanoTime() - attemptStartNs) / 1_000_000L;
            long waitMs = calibration.nextPollDelayMs(
                    device, TransitionCategory.SIDEBAR_OPEN, TRANSITION_POLL_MS, attemptElapsedMs, check);
            if (waitMs > 0L && !transitionWaiter.waitFor(waitMs)) {
                return new TransitionObservation(observed, check, true);
            }
        }
        throw new IllegalStateException("Unreachable sidebar transition polling state");
    }

    static TransitionObservation awaitSection(Predicate<Optional<SidebarSection>> accepted,
                                               SectionReader reader, Waiter waiter) {
        Optional<SidebarSection> observed = Optional.empty();
        boolean interrupted = false;
        for (int check = 1; check <= TRANSITION_POLL_CHECKS; check++) {
            observed = reader.read();
            if (accepted.test(observed) || check == TRANSITION_POLL_CHECKS) {
                return new TransitionObservation(observed, check, interrupted);
            }
            if (!waiter.waitFor(TRANSITION_POLL_MS)) {
                return new TransitionObservation(observed, check, true);
            }
        }
        throw new IllegalStateException("Unreachable sidebar transition polling state");
    }

    static boolean shouldRetryTrigger(int triggerTaps, TransitionObservation observation,
                                      Optional<SidebarSection> observed, boolean rootScreen) {
        return !observation.interrupted() && triggerTaps < MAX_TRIGGER_TAPS
                && observed.isEmpty() && rootScreen;
    }

    private static boolean shouldReopen(ScreenState state) {
        return state.section().isEmpty() && state.rootScreen();
    }

    private boolean interruptibleWait(long milliseconds) {
        try {
            Thread.sleep(milliseconds);
            return true;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    private record ScrollScanResult(ImageSearchResultData rowIcon, RawImageData frame,
                                    boolean boundaryReached, boolean completed) {}

    record TransitionObservation(Optional<SidebarSection> section, int checks, boolean interrupted) {}

    record ScreenState(Optional<SidebarSection> section, boolean rootScreen) {}

    @FunctionalInterface
    interface SectionReader {
        Optional<SidebarSection> read();
    }

    @FunctionalInterface
    interface ScreenStateReader {
        ScreenState read();
    }

    @FunctionalInterface
    interface Waiter {
        boolean waitFor(long milliseconds);
    }

    private enum ScrollDirection {
        TOWARD_BOTTOM(CommonGameAreas.SIDEBAR_SCROLL_TOWARD_BOTTOM_FROM,
                CommonGameAreas.SIDEBAR_SCROLL_TOWARD_BOTTOM_TO),
        TOWARD_TOP(CommonGameAreas.SIDEBAR_SCROLL_TOWARD_BOTTOM_TO,
                CommonGameAreas.SIDEBAR_SCROLL_TOWARD_BOTTOM_FROM);

        private final PointData from;
        private final PointData to;

        ScrollDirection(PointData from, PointData to) {
            this.from = from;
            this.to = to;
        }

        PointData from() {
            return from;
        }

        PointData to() {
            return to;
        }
    }
}
