package dev.frostguard.tasks.alliance;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.engine.helper.NavigationHelper.EventMenu;
import dev.frostguard.engine.helper.NavigationHelper.EventMenuOpenResult;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.engine.service.StatisticsService;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.tasks.events.EventPeriodVisit;
import dev.frostguard.vision.convert.GameTimeUtils;
import dev.frostguard.vision.convert.ImageConverter;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Clears unwanted shared Alliance Mobilization tasks for the whole alliance, for
 * a character ranked R4 or R5. Separate from {@link AllianceMobilizationRoutine},
 * which works on the character's own tasks and stops when its attempts are used.
 */
public class SharedMissionRefreshRoutine extends DelayedTask {

    static final AreaData BOARD = area(40, 650, 680, 1236);
    static final AreaData POPUP = area(20, 395, 700, 900);
    static final AreaData DESCRIPTION = area(240, 486, 672, 708);
    static final AreaData REJECTION_TEXT = area(86, 510, 634, 704);
    static final AreaData EVENT_TABS = area(20, 95, 700, 185);

    /** Reads every colour: isolating the slate text hides the highlighted part of the rejection prompt. */
    static final OcrSettingsData TEXT = OcrSettingsData.builder()
            .textLayout(OcrSettingsData.TextLayout.TEXT_BLOCK)
            .build();

    /**
     * The coins sit left of a shared card's centre and move with the length of the points value.
     * Personal 200% and 120% cards show the same coins at x=167 and x=487. A task that a member
     * accepted shows that member's name instead of coins.
     */
    private static final int[] CARD_CENTRES_X = {146, 360, 574};
    private static final int COINS_LEFT_OF_CENTRE = 30;
    private static final int COLUMN_TOLERANCE = 20;
    private static final int ROW_TOLERANCE = 18;
    /** The whole icon must be on screen to recognise a kept task. */
    private static final int ICON_ABOVE_COINS = 112;
    private static final int ICON_HALF_SIZE = 60;
    private static final int CARD_GONE_TOLERANCE = 25;

    static final int MATCH_THRESHOLD = 90;
    private static final int MAX_CARDS_ON_PAGE = 9;

    private static final PointData DRAG_LOW = new PointData(360, 1160);
    private static final PointData DRAG_HIGH = new PointData(360, 910);
    private static final int DRAG_MS = 1_200;
    private static final long PAGE_SETTLE_MS = 1_200;
    private static final int REPEATS_BEFORE_REST = 3;
    /** The tab strip walk missed a running event once, so one miss does not prove that the event is over. */
    private static final int MISSED_TABS_BEFORE_REST = 3;
    private static final String REFRESHES = "Shared Mobilization Tasks Refreshed";

    private static final int FINGERPRINT_SIZE = 16;
    private static final double SAME_ICON_DIFFERENCE = 9;
    private static final double SAME_PAGE_DIFFERENCE = 3;

    /** Icons whose description was read and is wanted. Icons keep their meaning, so this outlives a visit. */
    private final List<int[]> iconsToStay = new ArrayList<>();
    private Set<SharedMissionGroup> iconsReadFor = Set.of();
    private final Set<String> reportedDescriptions = new HashSet<>();
    private SharedMissionVisit.Outcome lastOutcome;
    private int sameOutcomes;
    private int missedTabs;
    private int incompleteSearches;

    public SharedMissionRefreshRoutine(AccountDescriptor profile, TpDailyTaskEnum tpTask) {
        super(profile, tpTask);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.ANY;
    }

    @Override
    public boolean provideDailyMissionProgress() {
        return false;
    }

    @Override
    protected boolean consumesStamina() {
        return false;
    }

    @Override
    protected void execute() {
        Set<SharedMissionGroup> unwanted = unwantedGroups();
        if (unwanted.isEmpty()) {
            LocalDateTime next = GameTimeUtils.dailyResetTime();
            logInfo(line("No task groups are selected, so there is nothing to refresh. Next check at "
                    + next.format(DATETIME_FORMATTER) + "."));
            reschedule(next);
            return;
        }
        EventMenuOpenResult opened = navigationHelper.openEventMenu(EventMenu.ALLIANCE_MOBILIZATION);
        respondToMenu(opened);
        if (opened != EventMenuOpenResult.REACHED) {
            return;
        }
        sleepTask(PAGE_SETTLE_MS);
        MobilizationScreen.RankingsDisplay rankings =
                MobilizationScreen.rankingsDisplay(emuManager.captureScreen(EMULATOR_NUMBER));
        if (rankings != null) {
            waitOutRankings(rankings, LocalDateTime.now());
            return;
        }
        if (!unwanted.equals(iconsReadFor)) {
            iconsToStay.clear();
            iconsReadFor = unwanted;
        }
        logInfo(line("Checking the board. Refreshing: " + unwanted));
        ScreenHost host = new ScreenHost();
        finish(SharedMissionVisit.run(host, unwanted));
        host.returnToBoard();
    }

    Set<SharedMissionGroup> unwantedGroups() {
        Set<SharedMissionGroup> unwanted = EnumSet.noneOf(SharedMissionGroup.class);
        for (SharedMissionGroup group : SharedMissionGroup.values()) {
            if (Boolean.TRUE.equals(profile.getConfig(group.setting(), Boolean.class))) {
                unwanted.add(group);
            }
        }
        return unwanted;
    }

    void respondToMenu(EventMenuOpenResult opened) {
        if (opened == EventMenuOpenResult.REACHED) {
            missedTabs = 0;
            incompleteSearches = 0;
            return;
        }
        if (opened == EventMenuOpenResult.TAB_ABSENT) {
            respondToMissedTab();
            return;
        }
        if (opened == EventMenuOpenResult.SEARCH_INCOMPLETE) {
            respondToIncompleteSearch();
            return;
        }
        LocalDateTime next = EventPeriodVisit.retryAt(LocalDateTime.now());
        logWarning(line("Events panel did not open. Retrying at " + next.format(DATETIME_FORMATTER)
                + "; " + snapshot("event-panel") + "."));
        reschedule(next);
    }

    /** The walk stopped early, so the event may be running: never rest until the reset for this. */
    private void respondToIncompleteSearch() {
        incompleteSearches++;
        LocalDateTime next = SharedMissionVisit.nextVisit(SharedMissionVisit.Outcome.UNVERIFIED,
                LocalDateTime.now(), GameTimeUtils.dailyResetTime(), incompleteSearches >= REPEATS_BEFORE_REST);
        logWarning(line("The Events strip search was incomplete (" + incompleteSearches
                + " in a row). Looking again at " + next.format(DATETIME_FORMATTER)
                + "; " + snapshot("event-navigation") + "."));
        reschedule(next);
    }

    /** The tab stays for about a day after the event with a page that has no tasks. */
    void waitOutRankings(MobilizationScreen.RankingsDisplay rankings, LocalDateTime now) {
        boolean timed = rankings.secondsLeft() > 0;
        LocalDateTime next = timed
                ? now.plusSeconds(rankings.secondsLeft()).plusMinutes(1)
                : GameTimeUtils.dailyResetTime();
        logInfo(line("The event has ended and shows its rankings; "
                + (timed ? "they close in " + rankings.secondsLeft() + "s"
                        : "their timer was not read, using the daily reset fallback")
                + ". Next check at " + next.format(DATETIME_FORMATTER) + "."));
        reschedule(next);
    }

    private void respondToMissedTab() {
        missedTabs++;
        String evidence = "The Alliance Mobilization tab was not found (" + missedTabs + " of "
                + MISSED_TABS_BEFORE_REST + " in a row); " + snapshot("tab-not-found");
        LocalDateTime next;
        if (missedTabs < MISSED_TABS_BEFORE_REST) {
            next = EventPeriodVisit.retryAt(LocalDateTime.now());
            logWarning(line(evidence + ". Looking again at " + next.format(DATETIME_FORMATTER) + "."));
        } else {
            missedTabs = 0;
            next = GameTimeUtils.dailyResetTime();
            logInfo(line(evidence + ". Treating the event as not active. Next check at "
                    + next.format(DATETIME_FORMATTER) + "."));
        }
        reschedule(next);
    }

    void finish(SharedMissionVisit.Result result) {
        sameOutcomes = result.outcome() == lastOutcome ? sameOutcomes + 1 : 1;
        lastOutcome = result.outcome();
        LocalDateTime next = SharedMissionVisit.nextVisit(result.outcome(), LocalDateTime.now(),
                GameTimeUtils.dailyResetTime(), sameOutcomes >= REPEATS_BEFORE_REST);
        if (result.refreshed() > 0) {
            StatisticsService.obtain().addToCounter(profile, REFRESHES, result.refreshed());
        }
        String message = result.reason() + ". Next check at " + next.format(DATETIME_FORMATTER);
        switch (result.outcome()) {
            case CHECKED -> logInfo(line(message + "."));
            case NOTHING_OPEN -> logInfo(line("No open shared task was found. Next check at "
                    + next.format(DATETIME_FORMATTER) + "."));
            case NOT_ALLOWED -> logWarning(line(message + "; " + snapshot("no-refresh-button") + "."));
            case UNVERIFIED -> logWarning(line(message + "; refreshed before that: " + result.refreshed()
                    + "; " + snapshot("unverified") + "."));
        }
        reschedule(next);
    }

    String snapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "sharedmissionrefresh", type, profile);
    }

    private static String line(String message) {
        return "Shared Mobilization: " + message;
    }

    private static SearchConfig search(AreaData area, int maxResults) {
        return SearchConfig.builder()
                .withMaxAttempts(1)
                .withThreshold(MATCH_THRESHOLD)
                .withArea(area)
                .withMaxResults(maxResults)
                .build();
    }

    private static AreaData area(int left, int top, int right, int bottom) {
        return new AreaData(new PointData(left, top), new PointData(right, bottom));
    }

    /** Keeps the coins of shared cards whose icon is on screen too, in reading order without duplicates. */
    static List<PointData> sharedCards(List<ImageSearchResultData> coins) {
        List<PointData> cards = new ArrayList<>();
        coins.stream()
                .map(ImageSearchResultData::getPoint)
                .filter(point -> columnCentre(point) != null)
                .filter(point -> iconArea(point).topLeft().getY() >= BOARD.topLeft().getY())
                .sorted(Comparator.comparingInt((PointData point) -> point.getY() / ROW_TOLERANCE)
                        .thenComparingInt(PointData::getX))
                .filter(point -> cards.stream().noneMatch(known -> isNear(known, point)))
                .forEach(cards::add);
        return cards;
    }

    private static Integer columnCentre(PointData coins) {
        for (int centre : CARD_CENTRES_X) {
            if (Math.abs(coins.getX() + COINS_LEFT_OF_CENTRE - centre) <= COLUMN_TOLERANCE) {
                return centre;
            }
        }
        return null;
    }

    private static boolean isNear(PointData first, PointData second) {
        return Math.abs(first.getX() - second.getX()) <= CARD_GONE_TOLERANCE
                && Math.abs(first.getY() - second.getY()) <= CARD_GONE_TOLERANCE;
    }

    private static PointData iconCentre(PointData coins) {
        return new PointData(columnCentre(coins), coins.getY() - ICON_ABOVE_COINS);
    }

    static AreaData iconArea(PointData coins) {
        int x = iconCentre(coins).getX();
        int y = iconCentre(coins).getY();
        return area(x - ICON_HALF_SIZE, y - ICON_HALF_SIZE, x + ICON_HALF_SIZE, y + ICON_HALF_SIZE);
    }

    /** The free prompt promises a new task after 30 minutes; a prompt that names gems is never confirmed. */
    static boolean isFreeRejection(String text) {
        String prompt = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("\\s+", "");
        return prompt.contains("rejectthismission")
                && prompt.contains(SharedMissionVisit.REPLACEMENT_MINUTES + "mins")
                && !prompt.contains("gem") && !prompt.contains("gens)");
    }

    static int[] fingerprint(BufferedImage screen, AreaData area) {
        PointData topLeft = area.topLeft();
        int width = area.bottomRight().getX() - topLeft.getX();
        int height = area.bottomRight().getY() - topLeft.getY();
        BufferedImage small = new BufferedImage(FINGERPRINT_SIZE, FINGERPRINT_SIZE, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = small.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(screen.getSubimage(topLeft.getX(), topLeft.getY(), width, height)
                .getScaledInstance(FINGERPRINT_SIZE, FINGERPRINT_SIZE, java.awt.Image.SCALE_AREA_AVERAGING), 0, 0, null);
        graphics.dispose();
        return small.getRGB(0, 0, FINGERPRINT_SIZE, FINGERPRINT_SIZE, null, 0, FINGERPRINT_SIZE);
    }

    /** Mean difference per colour channel. */
    static double difference(int[] first, int[] second) {
        long sum = 0;
        for (int i = 0; i < first.length; i++) {
            for (int shift = 0; shift <= 16; shift += 8) {
                sum += Math.abs(((first[i] >> shift) & 0xFF) - ((second[i] >> shift) & 0xFF));
            }
        }
        return sum / (3.0 * first.length);
    }

    static boolean isSameIcon(int[] first, int[] second) {
        return difference(first, second) <= SAME_ICON_DIFFERENCE;
    }

    private final class ScreenHost implements SharedMissionVisit.Host {

        private final Map<PointData, int[]> iconsOnPage = new HashMap<>();
        private PointData refreshButton;
        private PointData confirmButton;

        @Override
        public List<PointData> openCards() {
            List<PointData> cards = sharedCards(locateCoins());
            BufferedImage screen = screen();
            iconsOnPage.clear();
            cards.forEach(card -> iconsOnPage.put(card, fingerprint(screen, iconArea(card))));
            return cards;
        }

        private List<ImageSearchResultData> locateCoins() {
            List<ImageSearchResultData> coins = templateSearchHelper.locateAllPatterns(
                    TemplatesEnum.AM_CARD_POINTS, search(BOARD, MAX_CARDS_ON_PAGE));
            return coins == null ? List.of() : coins;
        }

        private BufferedImage screen() {
            return ImageConverter.toBufferedImage(emuManager.captureScreen(EMULATOR_NUMBER));
        }

        private ImageSearchResultData find(TemplatesEnum template, AreaData area) {
            return templateSearchHelper.locatePattern(template, search(area, 1));
        }

        @Override
        public boolean isKnownToStay(PointData card) {
            int[] icon = iconsOnPage.get(card);
            return iconsToStay.stream().anyMatch(known -> isSameIcon(known, icon));
        }

        @Override
        public void rememberToStay(PointData card) {
            iconsToStay.add(iconsOnPage.get(card));
        }

        @Override
        public void openCard(PointData card) {
            tapNear(iconCentre(card));
        }

        @Override
        public SharedMissionVisit.Popup popup() {
            if (!find(TemplatesEnum.AM_OPEN_MISSION_TITLE, POPUP).isFound()) {
                return SharedMissionVisit.Popup.CLOSED;
            }
            ImageSearchResultData refresh = find(TemplatesEnum.AM_OPEN_MISSION_REFRESH, POPUP);
            if (refresh.isFound()) {
                refreshButton = refresh.getPoint();
                return SharedMissionVisit.Popup.REFRESHABLE;
            }
            return find(TemplatesEnum.AM_OPEN_MISSION_ACCEPT, POPUP).isFound()
                    ? SharedMissionVisit.Popup.ACCEPT_ONLY
                    : SharedMissionVisit.Popup.TAKEN;
        }

        @Override
        public String readDescription() {
            return read(DESCRIPTION);
        }

        private String read(AreaData area) {
            try {
                String text = emuManager.readText(EMULATOR_NUMBER, area.topLeft(), area.bottomRight(), TEXT);
                return text == null ? "" : text.replaceAll("\\s+", " ").trim();
            } catch (IOException | OcrException exception) {
                logWarning(line("Text could not be read: " + exception.getMessage()));
                return "";
            }
        }

        @Override
        public void reportUnnamed(String description) {
            if (reportedDescriptions.add(description)) {
                logWarning(line("Left a task whose group is not known: \"" + description + "\"; "
                        + snapshot("unknown-task") + "."));
            }
        }

        @Override
        public void requestRefresh() {
            tapNear(refreshButton);
        }

        @Override
        public boolean isRejectionPrompt() {
            ImageSearchResultData confirm = find(TemplatesEnum.AM_REJECT_REFRESH, POPUP);
            if (!confirm.isFound() || !isFreeRejection(read(REJECTION_TEXT))) {
                return false;
            }
            confirmButton = confirm.getPoint();
            return true;
        }

        @Override
        public void confirmRejection() {
            tapNear(confirmButton);
        }

        @Override
        public boolean isCardGone(PointData card) {
            // An open popup blurs the board, which hides the coins as well.
            return isBoardVisible()
                    && locateCoins().stream().noneMatch(coins -> isNear(coins.getPoint(), card));
        }

        private boolean isBoardVisible() {
            return find(TemplatesEnum.ALLIANCE_MOBILIZATION_TAB, EVENT_TABS).isFound();
        }

        /** The confirmation can be open above the task, so two steps back at most. */
        private void returnToBoard() {
            for (int layer = 0; layer < 2 && !isBoardVisible(); layer++) {
                closePopup();
            }
        }

        @Override
        public void closePopup() {
            pressBack();
            sleepTask(SharedMissionVisit.CHECK_MS);
        }

        @Override
        public boolean nextPage() {
            int[] before = fingerprint(screen(), BOARD);
            emuManager.swipeScreen(EMULATOR_NUMBER, DRAG_LOW, DRAG_HIGH, DRAG_MS);
            sleepTask(PAGE_SETTLE_MS);
            return difference(before, fingerprint(screen(), BOARD)) > SAME_PAGE_DIFFERENCE;
        }

        @Override
        public void sleep(long millis) {
            sleepTask(millis);
        }

        @Override
        public void info(String message) {
            logInfo(line(message));
        }
    }
}
