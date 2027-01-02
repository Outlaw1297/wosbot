package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Locale;

import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.engine.helper.FurnacePanelDetector;
import dev.frostguard.engine.helper.WarAcademyCenterOutcome;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Starts one War Academy research on either Fire Crystal Tech or Flame Tech.
 * Both trees share the War Academy Research queue. Gem Finish is never used.
 */
public class WarAcademyResearchRoutine extends DelayedTask {

    enum Tree { FIRE_CRYSTAL, FLAME }

    private static final int QUEUE_READ_ATTEMPTS = 3;
    private static final int QUEUE_READ_RETRY_MILLIS = 400;
    private static final int ENTRY_RETRY_MINUTES = 5;
    private static final int BUSY_UNKNOWN_RETRY_MINUTES = 5;
    private static final int NOTHING_STARTABLE_HOURS = 1;
    private static final int LOCKED_FLAME_RETRY_HOURS = 1;
    private static final int INSUFFICIENT_RETRY_MINUTES = 60;
    private static final int RADIAL_READ_ATTEMPTS = 3;
    private static final int RADIAL_READ_RETRY_MILLIS = 500;
    private static final int TIMER_RETRY_MINUTES = 1;
    private static final int PAN_DURATION_MILLIS = 2500;
    private static final PointData TREE_PAN_UP_FROM = new PointData(360, 380);
    private static final PointData TREE_PAN_UP_TO = new PointData(360, 1050);
    private static final PointData TREE_PAN_DOWN_FROM = new PointData(360, 1050);
    private static final PointData TREE_PAN_DOWN_TO = new PointData(360, 380);
    private static final PointData TREE_PAN_RIGHT_FROM = new PointData(560, 700);
    private static final PointData TREE_PAN_RIGHT_TO = new PointData(140, 700);
    private static final PointData DIALOG_DISMISS = new PointData(360, 1180);
    static final AreaData DIALOG_BODY = AreaData.of(70, 280, 650, 1040);
    // The maxed label is faint brown on cream and is missed by a full-dialog OCR.
    static final AreaData MAXED_LABEL = AreaData.of(180, 700, 540, 820);
    // Obtain more title and close X sit lower than a typical top bar. On the
    // 2027-01-01 frames the title occupied y=132-156 and the X occupied y=123-157.
    static final AreaData OBTAIN_MORE_TITLE = AreaData.of(240, 124, 500, 162);
    static final AreaData OBTAIN_MORE_CLOSE = AreaData.of(648, 120, 688, 160);
    static final AreaData RESEARCH_BUTTON = AreaData.of(430, 930, 640, 1006);
    static final AreaData RESEARCH_LABEL = AreaData.of(430, 930, 650, 990);
    private static final OcrSettingsData TITLE_OCR = OcrSettingsData.assembler()
            .textLayout(OcrSettingsData.TextLayout.SINGLE_LINE)
            .build();
    public WarAcademyResearchRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.HOME;
    }

    @Override
    protected void execute() {
        Tree tree = tree();
        shortageSeen = false;
        unknownHandled = false;
        researchPolicy = WarAcademyResearchPolicy.from(profile);
        logInfo(logLine("Research policy: Fire Crystal " + researchPolicy.fireCrystalFocus().label()
                + ", Flame " + researchPolicy.flameFocus().label() + "."));
        navigationHelper.ensureCorrectScreenLocation(LaunchPoint.HOME);
        marchHelper.openLeftMenuCitySection(true);

        WarAcademyResearchQueue.Reading queue = readQueue();
        logInfo(logLine("War Academy Research queue: " + queue.state() + " ('" + queue.text() + "')"));
        switch (queue.state()) {
            case RUNNING -> {
                Duration delay = ResearchTimerPolicy.recheckDelay(queue.remaining());
                LocalDateTime next = LocalDateTime.now().plus(delay);
                logInfo(logLine("War Academy research is busy for "
                        + GameTimeUtils.formatDuration(queue.remaining())
                        + ". Next check at " + next + "."));
                reschedule(next);
                return;
            }
            case UNKNOWN -> {
                retryUnknown("queue OCR was unreadable");
                return;
            }
            case ABSENT -> {
                LocalDateTime next = GameTimeUtils.dailyResetTime();
                logInfo(logLine("War Academy Research is not on the City sidebar. Next check at " + next + "."));
                reschedule(next);
                return;
            }
            case IDLE -> { }
        }

        WarAcademyCenterOutcome navigation = navigationHelper.centerOnWarAcademy();
        if (navigation == WarAcademyCenterOutcome.NOT_UNLOCKED) {
            LocalDateTime next = GameTimeUtils.dailyResetTime();
            logInfo(logLine("War Academy is not unlocked. Next check at " + next + "."));
            reschedule(next);
            return;
        }
        if (navigation != WarAcademyCenterOutcome.REACHED) {
            logWarning(logLine("Could not center War Academy."));
            reschedule(LocalDateTime.now().plusMinutes(ENTRY_RETRY_MINUTES));
            return;
        }

        WarAcademyRadial.Menu radial = readRadial();
        if (!radial.visible()) {
            logWarning(logLine("War Academy radial was not readable; " + radial.evidence() + "."));
            reschedule(nextCheckWhenEntryFailed(LocalDateTime.now()));
            return;
        }
        if (tree == Tree.FLAME && radial.flameLocked()) {
            LocalDateTime next = nextCheckWhenFlameLocked(LocalDateTime.now());
            logInfo(logLine("Flame Tech is locked. Next check at " + next + "."));
            reschedule(next);
            return;
        }

        if (!openTree(tree, radial)) {
            logWarning(logLine(treeLabel(tree) + " did not open; " + radial.evidence() + "."));
            reschedule(nextCheckWhenEntryFailed(LocalDateTime.now()));
            return;
        }

        PointData started = tree == Tree.FIRE_CRYSTAL ? startFireCrystal() : startFlameTech();
        if (started == null) {
            return;
        }

        if (!confirmResearchStarted()) {
            return;
        }

        Duration remaining = readRunningTime();
        if (remaining != null) {
            Duration delay = ResearchTimerPolicy.recheckDelay(remaining);
            LocalDateTime next = LocalDateTime.now().plus(delay);
            logInfo(logLine("Started " + treeLabel(tree) + " research lasting "
                    + GameTimeUtils.formatDuration(remaining) + ". Next check at " + next + "."));
            reschedule(next);
            return;
        }
        logWarning(logLine("Research start was confirmed, but the timer was unreadable."));
        reschedule(LocalDateTime.now().plusMinutes(TIMER_RETRY_MINUTES));
    }

    static LocalDateTime nextCheckWhenFlameLocked(LocalDateTime now) {
        return now.plusHours(LOCKED_FLAME_RETRY_HOURS);
    }

    static LocalDateTime nextCheckWhenEntryFailed(LocalDateTime now) {
        return now.plusMinutes(ENTRY_RETRY_MINUTES);
    }

    private Tree tree() {
        return tpTask == TpDailyTaskEnum.FLAME_TECH ? Tree.FLAME : Tree.FIRE_CRYSTAL;
    }

    private WarAcademyResearchQueue.Reading readQueue() {
        WarAcademyResearchQueue.Reading queue = WarAcademyResearchQueue.read(emuManager.captureScreen(EMULATOR_NUMBER));
        for (int attempt = 1; attempt < QUEUE_READ_ATTEMPTS
                && queue.state() == WarAcademyResearchQueue.State.UNKNOWN; attempt++) {
            sleepTask(QUEUE_READ_RETRY_MILLIS);
            WarAcademyResearchQueue.Reading next = WarAcademyResearchQueue.read(
                    emuManager.captureScreen(EMULATOR_NUMBER));
            if (next.state() != WarAcademyResearchQueue.State.UNKNOWN) {
                queue = next;
            }
        }
        return queue;
    }

    private WarAcademyRadial.Menu readRadial() {
        WarAcademyRadial.Menu menu = WarAcademyRadial.Menu.missing("radial was not read");
        for (int attempt = 0; attempt < RADIAL_READ_ATTEMPTS; attempt++) {
            if (attempt > 0) {
                sleepTask(RADIAL_READ_RETRY_MILLIS);
            }
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            menu = WarAcademyRadial.inspect(matcher(frame), ImageConverter.toBufferedImage(frame));
            if (menu.visible()) {
                return menu;
            }
        }
        return menu;
    }

    private boolean openTree(Tree tree, WarAcademyRadial.Menu radial) {
        PointData button = tree == Tree.FIRE_CRYSTAL ? radial.fireCrystal() : radial.flameTech();
        tapNear(button);
        sleepTask(1500);
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        if (tree == Tree.FIRE_CRYSTAL) {
            return FireCrystalTechScreen.isOpen(ocr(frame, FireCrystalTechScreen.TITLE, TITLE_OCR));
        }
        return FlameTechScreen.isOpen(ocr(frame, FlameTechScreen.TREE_TITLE, TITLE_OCR));
    }

    private FurnacePanelDetector.Matcher matcher(RawImageData frame) {
        return (template, area, threshold) -> emuManager.locatePattern(
                EMULATOR_NUMBER, frame, template, area.topLeft(), area.bottomRight(), threshold);
    }

    private PointData startFireCrystal() {
        SurveyBest best = null;
        for (int view = 0; view < 6; view++) {
            checkPreemption();
            RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
            List<FireCrystalTechScreen.Candidate> candidates = FireCrystalTechScreen.incompleteCandidates(frame);
            logInfo(logLine("Fire Crystal Tech view " + (view + 1) + " has "
                    + candidates.size() + " incomplete badge(s)."));
            for (FireCrystalTechScreen.Candidate candidate : candidates) {
                SurveyBest found = surveyCandidate(
                        Tree.FIRE_CRYSTAL, candidate.tap(), candidate.badgeText(), view, null);
                if (unknownHandled) {
                    return null;
                }
                best = better(best, found);
            }
            panFireCrystal(view);
        }
        return startSurveyed(Tree.FIRE_CRYSTAL, best, "No startable Fire Crystal Tech node was found.");
    }

    private boolean shortageSeen;
    private boolean unknownHandled;
    private WarAcademyResearchPolicy researchPolicy = WarAcademyResearchPolicy.defaults();

    private PointData startFlameTech() {
        SurveyBest best = null;
        for (FlameTechScreen.Tab tab : flameTabs()) {
            checkPreemption();
            tapInside(tab.tapArea());
            sleepTask(800);
            // Opening Flame Tech lands on the lower rows. The root node and the
            // first MAX row sit above that default view.
            resetFlameTechToTop();
            for (int view = 0; view < 4; view++) {
                checkPreemption();
                RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
                List<FlameTechScreen.Candidate> candidates = FlameTechScreen.incompleteCandidates(frame, tab);
                logInfo(logLine(tab.label() + " view " + (view + 1) + " has "
                        + candidates.size() + " incomplete badge(s)."));
                for (FlameTechScreen.Candidate candidate : candidates) {
                    SurveyBest found = surveyCandidate(
                            Tree.FLAME, candidate.tap(), candidate.badgeText(), view, tab);
                    if (unknownHandled) {
                        return null;
                    }
                    best = better(best, found);
                }
                if (view < 3) {
                    panFlameTechDown();
                }
            }
        }
        return startSurveyed(Tree.FLAME, best, "No startable Flame Tech node was found.");
    }

    private List<FlameTechScreen.Tab> flameTabs() {
        return switch (researchPolicy.flameFocus()) {
            case INFANTRY -> List.of(FlameTechScreen.Tab.INFANTRY);
            case LANCER -> List.of(FlameTechScreen.Tab.LANCER);
            case MARKSMAN -> List.of(FlameTechScreen.Tab.MARKSMAN);
            case EVEN -> List.of(FlameTechScreen.Tab.values());
        };
    }

    private SurveyBest surveyCandidate(
            Tree tree, PointData tap, String badgeText, int view, FlameTechScreen.Tab tab) {
        logInfo(logLine("Surveying node badge '" + badgeText + "' at (" + tap.getX() + ", " + tap.getY() + ")."));
        tapNear(tap);
        sleepTask(1000);
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        String dialog = readDialog(frame);
        boolean research = researchButtonVisible(frame, dialog);
        boolean obtainMore = obtainMoreVisible(frame);
        WarAcademyDialogClassifier.State state = WarAcademyDialogClassifier.classify(research, obtainMore, dialog);
        WarAcademyNodeClassifier.Node node = WarAcademyNodeClassifier.classify(dialog);
        logInfo(logLine("Node dialog: " + state + " ('" + dialog.replace('\n', ' ') + "')"));
        dismissDialog(state);
        if (unknownHandled) {
            return null;
        }
        if (state != WarAcademyDialogClassifier.State.STARTABLE || !researchPolicy.accepts(tree, node)) {
            if (state == WarAcademyDialogClassifier.State.STARTABLE) {
                logInfo(logLine("Skipping '" + node.title().replace('\n', ' ')
                        + "' because it is outside the current research policy."));
            }
            return null;
        }
        return new SurveyBest(tap, badgeText, view, tab, researchPolicy.rank(tree, node), node);
    }

    private PointData startSurveyed(Tree tree, SurveyBest best, String noneFound) {
        if (best == null) {
            finishWithoutStart(noneFound);
            return null;
        }
        logInfo(logLine("Starting surveyed node '" + best.badgeText() + "' rank " + best.rank()
                + " ('" + best.node().title().replace('\n', ' ') + "')."));
        if (!reopenSurveyView(tree, best)) {
            finishWithoutStart("Could not return to the surveyed War Academy node.");
            return null;
        }
        return tryStart(best.tap(), best.badgeText());
    }

    private boolean reopenSurveyView(Tree tree, SurveyBest best) {
        pressBack();
        sleepTask(800);
        WarAcademyRadial.Menu radial = readRadial();
        if (!radial.visible() || !openTree(tree, radial)) {
            return false;
        }
        if (tree == Tree.FLAME && best.tab() != null) {
            tapInside(best.tab().tapArea());
            sleepTask(800);
            resetFlameTechToTop();
            for (int view = 0; view < best.view(); view++) {
                panFlameTechDown();
            }
            return true;
        }
        for (int view = 0; view < best.view(); view++) {
            panFireCrystal(view);
        }
        return true;
    }

    private static SurveyBest better(SurveyBest current, SurveyBest candidate) {
        if (candidate == null) {
            return current;
        }
        if (current == null || candidate.rank() < current.rank()) {
            return candidate;
        }
        return current;
    }

    private record SurveyBest(
            PointData tap,
            String badgeText,
            int view,
            FlameTechScreen.Tab tab,
            int rank,
            WarAcademyNodeClassifier.Node node) {
    }

    private void resetFlameTechToTop() {
        for (int swipe = 0; swipe < 4; swipe++) {
            swipe(TREE_PAN_UP_FROM, TREE_PAN_UP_TO, PAN_DURATION_MILLIS);
            sleepTask(800);
        }
    }

    private void panFlameTechDown() {
        swipe(TREE_PAN_DOWN_FROM, TREE_PAN_DOWN_TO, PAN_DURATION_MILLIS);
        sleepTask(800);
    }

    private void finishWithoutStart(String noneFound) {
        if (shortageSeen) {
            logWarning(logLine("Missing Fire Crystal Shards or Refined Fire Crystals. Rechecking in "
                    + INSUFFICIENT_RETRY_MINUTES + " min."));
            reschedule(LocalDateTime.now().plusMinutes(INSUFFICIENT_RETRY_MINUTES));
            return;
        }
        logInfo(logLine(noneFound));
        reschedule(LocalDateTime.now().plusHours(NOTHING_STARTABLE_HOURS));
    }

    private PointData tryStart(PointData tap, String badgeText) {
        logInfo(logLine("Trying node badge '" + badgeText + "' at (" + tap.getX() + ", " + tap.getY() + ")."));
        tapNear(tap);
        sleepTask(1000);
        RawImageData frame = emuManager.captureScreen(EMULATOR_NUMBER);
        String dialog = readDialog(frame);
        boolean research = researchButtonVisible(frame, dialog);
        boolean obtainMore = obtainMoreVisible(frame);
        WarAcademyDialogClassifier.State state = WarAcademyDialogClassifier.classify(research, obtainMore, dialog);
        WarAcademyNodeClassifier.Node node = WarAcademyNodeClassifier.classify(dialog);
        logInfo(logLine("Node dialog: " + state + " ('" + dialog.replace('\n', ' ') + "')"));
        if (state == WarAcademyDialogClassifier.State.STARTABLE && !researchPolicy.accepts(tree(), node)) {
            tapNear(DIALOG_DISMISS);
            sleepTask(500);
            logInfo(logLine("Surveyed node no longer matches the research policy."));
            return null;
        }
        if (state == WarAcademyDialogClassifier.State.STARTABLE) {
            tapInside(RESEARCH_BUTTON);
            sleepTask(1200);
            RawImageData after = emuManager.captureScreen(EMULATOR_NUMBER);
            if (obtainMoreVisible(after)) {
                closeObtainMore();
                shortageSeen = true;
                logInfo(logLine("This node is missing Fire Crystal Shards or Refined Fire Crystals."));
                return null;
            }
            return tap;
        }
        if (state == WarAcademyDialogClassifier.State.INSUFFICIENT) {
            closeObtainMore();
            shortageSeen = true;
            return null;
        }
        dismissDialog(state);
        return null;
    }

    private String readDialog(RawImageData frame) {
        return ocr(frame, DIALOG_BODY, OcrSettingsData.forTextBlock())
                + " " + ocr(frame, MAXED_LABEL, OcrSettingsData.forTextBlock());
    }

    private void dismissDialog(WarAcademyDialogClassifier.State state) {
        if (state == WarAcademyDialogClassifier.State.INSUFFICIENT) {
            closeObtainMore();
            shortageSeen = true;
            return;
        }
        tapNear(DIALOG_DISMISS);
        sleepTask(500);
        if (state == WarAcademyDialogClassifier.State.UNKNOWN) {
            retryUnknown("node dialog was unknown");
            unknownHandled = true;
        }
    }

    private boolean confirmResearchStarted() {
        ImageSearchResultData help = templateSearchHelper.locatePattern(
                TemplatesEnum.RESEARCH_HELP_BUTTON,
                researchActionSearch());
        if (help != null && help.isFound()) {
            logInfo(logLine("War Academy Help button detected. Pressing it."));
            tapInside(help);
            sleepTask(400);
        }
        ImageSearchResultData speedup = templateSearchHelper.locatePattern(
                TemplatesEnum.RESEARCH_SPEEDUP_BUTTON,
                researchActionSearch());
        if (speedup != null && speedup.isFound()) {
            return true;
        }
        marchHelper.openLeftMenuCitySection(true);
        WarAcademyResearchQueue.Reading queue = readQueue();
        if (queue.state() == WarAcademyResearchQueue.State.RUNNING) {
            return true;
        }
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "war-academy-research", "start-unconfirmed", profile);
        logWarning(logLine("War Academy research start was not confirmed. " + snapshot));
        reschedule(LocalDateTime.now().plusMinutes(TIMER_RETRY_MINUTES));
        return false;
    }

    private Duration readRunningTime() {
        marchHelper.openLeftMenuCitySection(true);
        WarAcademyResearchQueue.Reading queue = readQueue();
        return queue.remaining();
    }

    private void panFireCrystal(int view) {
        switch (researchPolicy.fireCrystalFocus()) {
            case MARKSMAN -> swipe(TREE_PAN_UP_FROM, TREE_PAN_UP_TO, PAN_DURATION_MILLIS);
            case LANCER -> swipe(TREE_PAN_DOWN_FROM, TREE_PAN_DOWN_TO, PAN_DURATION_MILLIS);
            case INFANTRY -> {
                if (view == 0) {
                    swipe(TREE_PAN_RIGHT_FROM, TREE_PAN_RIGHT_TO, PAN_DURATION_MILLIS);
                } else {
                    swipe(TREE_PAN_DOWN_FROM, TREE_PAN_DOWN_TO, PAN_DURATION_MILLIS);
                }
            }
            case EVEN -> {
                switch (view) {
                    case 0 -> swipe(TREE_PAN_UP_FROM, TREE_PAN_UP_TO, PAN_DURATION_MILLIS);
                    case 1, 2 -> swipe(TREE_PAN_DOWN_FROM, TREE_PAN_DOWN_TO, PAN_DURATION_MILLIS);
                    case 3 -> swipe(TREE_PAN_RIGHT_FROM, TREE_PAN_RIGHT_TO, PAN_DURATION_MILLIS);
                    default -> swipe(TREE_PAN_DOWN_FROM, TREE_PAN_DOWN_TO, PAN_DURATION_MILLIS);
                }
            }
        }
        sleepTask(800);
    }

    private boolean researchButtonVisible(RawImageData frame, String dialog) {
        ImageSearchResultData research = emuManager.locatePattern(
                EMULATOR_NUMBER, frame, TemplatesEnum.RESEARCH_TEXT, 80.0);
        if (research != null && research.isFound()) {
            return true;
        }
        String label = ocr(frame, RESEARCH_LABEL, TITLE_OCR);
        return label.toLowerCase(Locale.ROOT).contains("research");
    }

    private boolean obtainMoreVisible(RawImageData frame) {
        String title = ocr(frame, OBTAIN_MORE_TITLE, TITLE_OCR);
        return title.toLowerCase(Locale.ROOT).contains("obtain");
    }

    private void closeObtainMore() {
        tapInside(OBTAIN_MORE_CLOSE);
        sleepTask(500);
        if (obtainMoreVisible(emuManager.captureScreen(EMULATOR_NUMBER))) {
            pressBack();
            sleepTask(400);
        }
    }

    private void retryUnknown(String reason) {
        LocalDateTime retryAt = LocalDateTime.now().plusMinutes(BUSY_UNKNOWN_RETRY_MINUTES);
        String snapshot = TaskDiagnosticSnapshots.capture(
                emuManager, EMULATOR_NUMBER, "war-academy-research", "unknown", profile);
        logWarning(logLine("War Academy research state is unknown; " + reason
                + ". Retrying at " + retryAt + "; " + snapshot + "."));
        reschedule(retryAt);
    }

    private String ocr(RawImageData frame, AreaData area, OcrSettingsData settings) {
        if (frame == null) {
            return "";
        }
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text.trim();
        } catch (OcrException | RuntimeException failure) {
            return "";
        }
    }

    private static dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig researchActionSearch() {
        return dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig.builder()
                .withMaxAttempts(3)
                .withDelay(300)
                .withThreshold(88)
                .build();
    }

    private static String treeLabel(Tree tree) {
        return tree == Tree.FLAME ? "Flame Tech" : "Fire Crystal Tech";
    }

    private String logLine(String note) {
        return "WarAcademyResearchRoutine | " + note;
    }
}
