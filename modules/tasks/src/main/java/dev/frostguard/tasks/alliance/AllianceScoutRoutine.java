package dev.frostguard.tasks.alliance;

import java.io.IOException;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.frostguard.api.configs.TemplatesEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.api.domain.OcrSettingsData;
import dev.frostguard.api.domain.PointData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.tasks.diagnostics.TaskDiagnosticSnapshots;
import dev.frostguard.engine.helper.TemplateSearchHelper.SearchConfig;
import dev.frostguard.engine.nav.CommonGameAreas;
import dev.frostguard.engine.schedule.DelayedTask;
import dev.frostguard.engine.schedule.LaunchPoint;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.CityResult;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Event;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.Order;
import dev.frostguard.tasks.alliance.AllianceScoutRuns.State;
import dev.frostguard.tasks.alliance.AllianceScoutVisit.Outcome;
import dev.frostguard.vision.ocr.OcrEngine;
import dev.frostguard.vision.ocr.OcrException;

/**
 * Scouts a list of cities once and saves what the reports say about their troops. It runs only on an order from
 * the panel and never repeats on its own.
 */
public class AllianceScoutRoutine extends DelayedTask {

    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss");
    private static final DateTimeFormatter SHOWN_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private final Map<ScoutTarget, CityResult> results = new LinkedHashMap<>();
    private LocalDateTime startedAt;

    public AllianceScoutRoutine(AccountDescriptor profile, TpDailyTaskEnum task) {
        super(profile, task);
    }

    @Override
    protected LaunchPoint getRequiredStartLocation() {
        return LaunchPoint.WORLD;
    }

    /** Another task in between would leave the map and can use the march slots. */
    @Override
    protected boolean acceptsInjections() {
        return false;
    }

    @Override
    protected void execute() {
        setRecurring(false);
        Optional<Order> order = AllianceScoutRuns.take(profile.getId());
        if (order.isEmpty()) {
            logInfo(line("No scouting order is waiting, so nothing was sent."));
            return;
        }
        results.clear();
        startedAt = LocalDateTime.now();
        try {
            scout(order.get());
        } catch (RuntimeException exception) {
            // Preemption and connection failures belong to the queue, but the scouts already sent count.
            report(State.FAILED, "Interrupted: " + exception.getMessage());
            throw exception;
        }
    }

    void scout(Order order) {
        logInfo(line("Scouting " + order.targets().size() + " cities of [" + order.allianceTag()
                + "], minimum furnace level " + order.minimumLevel() + "."));
        MapHost map = new MapHost(order);
        AllianceScoutVisit.Result visit = AllianceScoutVisit.run(map, order.targets(), order.minimumLevel());
        List<ScoutTarget> sent = visit.with(Outcome.SENT);
        if (visit.stopReason() != null) {
            logWarning(line("Stopped early: " + visit.stopReason() + "; " + snapshot("stopped") + "."));
        }
        if (!sent.isEmpty()) {
            publish(State.RUNNING, "Reading " + sent.size() + " reports", null);
            ScoutReportVisit.Result reports = ScoutReportVisit.run(new MailHost(map), sent,
                    Duration.between(startedAt, LocalDateTime.now()));
            applyReports(sent, reports);
            map.returnToMap();
        }
        long scouted = results.values().stream().filter(result -> result.report() != null).count();
        report(visit.stopReason() == null ? State.FINISHED : State.FAILED, scouted + " of " + order.targets().size()
                + " cities have a report" + (visit.stopReason() == null ? "" : ". Stopped early: " + visit.stopReason()));
    }

    private void applyReports(List<ScoutTarget> sent, ScoutReportVisit.Result reports) {
        List<ScoutTarget> missing = sent.stream().filter(target -> !reports.reports().containsKey(target)).toList();
        String cause = causeOfMissing(reports.opened(), missing.size(), reports.failures());
        reports.reports().forEach((target, report) -> results.computeIfPresent(target, (city, old) -> new CityResult(
                city, report.isPresent() ? "Scouted" : "Scout sent, report could not be read", old.sentAt(),
                report.orElse(null))));
        missing.forEach(target -> results.computeIfPresent(target,
                (city, old) -> new CityResult(city, cause, old.sentAt(), null)));
        if (!reports.opened()) {
            logWarning(line("The war mail could not be opened; " + snapshot("mail") + "."));
        }
    }

    /** A failure page names no city, so the cause is certain only when the numbers match. */
    static String causeOfMissing(boolean mailOpened, int missing, int failures) {
        if (!mailOpened) {
            return "Scout sent, mail could not be opened";
        }
        return missing == failures ? "Raised a shield before the scout arrived" : "Scout sent, no report found";
    }

    private void report(State state, String message) {
        Path file = results.isEmpty() ? null : save();
        String where = file == null ? "" : ". Results: " + file;
        if (state == State.FINISHED) {
            logInfo(line(message + where));
        } else {
            logWarning(line(message + where));
        }
        publish(state, message, file);
    }

    private Path save() {
        Path file = resultsFile();
        try {
            ScoutResultsCsv.write(file, List.copyOf(results.values()));
            return file;
        } catch (IOException exception) {
            logError(line("The results could not be saved to " + file + ": " + exception.getMessage()));
            return null;
        }
    }

    Path resultsFile() {
        return WorkspacePaths.current().root().resolve("alliance-scouting")
                .resolve(profile.getId() + "-" + startedAt.format(FILE_TIME) + ".csv");
    }

    private void publish(State state, String message, Path file) {
        AllianceScoutRuns.publish(new Event(profile.getId(), state, message, List.copyOf(results.values()), file));
    }

    private String snapshot(String type) {
        return TaskDiagnosticSnapshots.capture(emuManager, EMULATOR_NUMBER, "alliancescout", type, profile);
    }

    private String line(String note) {
        return "AllianceScoutRoutine | " + note;
    }

    static String describe(Outcome outcome) {
        return switch (outcome) {
            case SENT -> "Scout sent";
            case SHIELDED -> "Shielded";
            case NOT_THERE -> "No city at this position";
            case OTHER_ALLIANCE -> "In another alliance";
            case NOT_OFFERED -> "Scouting not possible";
            case BELOW_MINIMUM_FURNACE -> "Below the minimum furnace level";
            case UNREADABLE -> "Scout window did not open";
        };
    }

    private String readText(RawImageData frame, AreaData area, OcrSettingsData settings) {
        try {
            String text = OcrEngine.recognizeText(frame, area.topLeft(), area.bottomRight(), settings);
            return text == null ? "" : text;
        } catch (OcrException exception) {
            logWarning(line("Text could not be read: " + exception.getMessage()));
            return "";
        }
    }

    private static AreaData area(int left, int top, int right, int bottom) {
        return new AreaData(new PointData(left, top), new PointData(right, bottom));
    }

    /** The world map, city cards and the scout window. */
    private final class MapHost implements AllianceScoutVisit.Host {

        private static final AreaData COORDINATE_BAR = area(300, 1055, 410, 1080);
        private static final AreaData X_FIELD = area(215, 615, 275, 637);
        private static final AreaData Y_FIELD = area(483, 615, 543, 637);
        /** Outside the fields, inside the coordinate window. */
        private static final AreaData KEYBOARD_CLOSE = area(180, 430, 220, 444);
        private static final AreaData GO_BUTTON = area(310, 738, 410, 766);
        private static final int COORDINATE_DIGITS = 5;
        private static final int MOVE_ATTEMPTS = 3;
        private static final int BACK_ATTEMPTS = 4;
        /** A city stands a little above the point that the coordinates name. */
        private static final PointData CENTRE_CITY = new PointData(358, 570);
        private static final AreaData CONFIRM_BUTTON = area(290, 800, 430, 826);

        private final Order order;

        private MapHost(Order order) {
            this.order = order;
        }

        private ScoutScreen screen() {
            return new ScoutScreen(emuManager.captureScreen(EMULATOR_NUMBER), AllianceScoutRoutine.this::readText);
        }

        @Override
        public boolean moveMapTo(ScoutTarget target) {
            for (int attempt = 1; attempt <= MOVE_ATTEMPTS; attempt++) {
                if (screen().isMapAt(target)) {
                    return true;
                }
                // A popup over the map must not receive these taps.
                if (!returnToMap()) {
                    return false;
                }
                tapInside(COORDINATE_BAR);
                sleepTask(700);
                enter(X_FIELD, target.x());
                enter(Y_FIELD, target.y());
                tapInside(GO_BUTTON);
                sleepTask(1_500);
            }
            return screen().isMapAt(target);
        }

        private void enter(AreaData field, int value) {
            tapInside(field);
            sleepTask(300);
            emuManager.clearText(EMULATOR_NUMBER, COORDINATE_DIGITS);
            emuManager.writeText(EMULATOR_NUMBER, String.valueOf(value));
            sleepTask(200);
            tapInside(KEYBOARD_CLOSE);
            sleepTask(300);
        }

        @Override
        public boolean isUnderThreat() {
            return screen().isUnderThreat();
        }

        @Override
        public void openCity() {
            tapNear(CENTRE_CITY, 4);
        }

        @Override
        public AllianceScoutVisit.Card card(ScoutTarget target) {
            return screen().card(target, order.allianceTag());
        }

        @Override
        public void tapScout() {
            screen().scoutButton().ifPresent(AllianceScoutRoutine.this::tapInside);
        }

        @Override
        public AllianceScoutVisit.Window window(ScoutTarget target) {
            return screen().window(target);
        }

        @Override
        public int meatPrice() {
            return screen().meatPrice();
        }

        @Override
        public void confirmScout() {
            tapInside(CONFIRM_BUTTON);
        }

        @Override
        public AllianceScoutVisit.Confirmed confirmed() {
            return screen().confirmed();
        }

        @Override
        public boolean hasFreeSlot() {
            return screen().hasFreeSlot();
        }

        @Override
        public boolean returnToMap() {
            for (int attempt = 1; attempt <= BACK_ATTEMPTS; attempt++) {
                if (screen().isMap()) {
                    return true;
                }
                pressBack();
                sleepTask(900);
            }
            return screen().isMap();
        }

        @Override
        public void sleep(long millis) {
            sleepTask(millis);
        }

        @Override
        public void settled(AllianceScoutVisit.Entry entry) {
            boolean sent = entry.outcome() == Outcome.SENT;
            results.put(entry.target(), new CityResult(entry.target(), describe(entry.outcome()),
                    sent ? LocalDateTime.now().format(SHOWN_TIME) : "", null));
            String progress = results.size() + " of " + order.targets().size() + ": " + entry.target() + ", "
                    + describe(entry.outcome());
            logInfo(line(progress));
            publish(State.RUNNING, progress, null);
        }
    }

    /** The Wars tab of Mail. Delete, Star and Share sit at the bottom edge and are never tapped. */
    private final class MailHost implements ScoutReportVisit.Host {

        private static final AreaData WARS_TAB = area(60, 108, 110, 132);
        private static final AreaData NEWEST_MAIL = area(280, 225, 440, 255);
        private static final AreaData NEXT_ARROW = area(682, 630, 698, 650);
        private static final AreaData LOOTABLE_TITLE = area(320, 398, 400, 414);
        private static final AreaData OWNER_ROW_ARROW = area(412, 652, 428, 670);
        private static final PointData SWIPE_FROM = new PointData(300, 1080);
        private static final PointData SWIPE_TO = new PointData(300, 480);
        private static final int MAX_TROOP_FRAMES = 9;
        private static final int PAGE_CHECKS = 8;
        private static final long PAGE_CHECK_MS = 400;

        private final MapHost map;
        private final ScoutReportReader reader = new ScoutReportReader(AllianceScoutRoutine.this::readText);
        private ScoutReportVisit.Page previous;
        private RawImageData pageFrame;

        private MailHost(MapHost map) {
            this.map = map;
        }

        private RawImageData frame() {
            return emuManager.captureScreen(EMULATOR_NUMBER);
        }

        @Override
        public boolean open() {
            if (!map.returnToMap()) {
                return false;
            }
            ImageSearchResultData mail = templateSearchHelper.locatePattern(TemplatesEnum.MAIL_MENU,
                    SearchConfig.builder().withArea(CommonGameAreas.HOME_MAIL_ICON).withMaxAttempts(3)
                            .withDelay(300L).build());
            if (!mail.isFound()) {
                return false;
            }
            tapInside(mail);
            sleepTask(1_200);
            tapInside(WARS_TAB);
            sleepTask(1_000);
            tapInside(NEWEST_MAIL);
            for (int check = 1; check <= PAGE_CHECKS; check++) {
                sleepTask(PAGE_CHECK_MS);
                if (reader.time(frame()).isPresent()) {
                    return true;
                }
            }
            return false;
        }

        @Override
        public ScoutReportVisit.Page page() {
            ScoutReportVisit.Page page = null;
            for (int check = 1; check <= PAGE_CHECKS; check++) {
                sleepTask(PAGE_CHECK_MS);
                pageFrame = frame();
                page = identify(pageFrame);
                if (page != null && !page.equals(previous)) {
                    break;
                }
            }
            previous = page;
            return page == null ? new ScoutReportVisit.Page(ScoutReportVisit.Kind.OTHER, null,
                    reader.time(pageFrame).orElse(null)) : page;
        }

        /** Returns {@code null} while the page is not recognizable yet. */
        private ScoutReportVisit.Page identify(RawImageData frame) {
            Optional<ScoutTarget> position = reader.position(frame);
            ScoutReportVisit.Kind kind = position.isPresent() && reader.infoButton(frame).isPresent()
                    ? ScoutReportVisit.Kind.REPORT
                    : reader.isFailure(frame) ? ScoutReportVisit.Kind.FAILURE
                    : reader.isBattle(frame) ? ScoutReportVisit.Kind.OTHER : null;
            return kind == null ? null : new ScoutReportVisit.Page(kind,
                    kind == ScoutReportVisit.Kind.REPORT ? position.get() : null, reader.time(frame).orElse(null));
        }

        @Override
        public Optional<ScoutReport> read(ScoutTarget target) {
            RawImageData page = pageFrame;
            reader.infoButton(page).ifPresent(AllianceScoutRoutine.this::tapInside);
            sleepTask(700);
            RawImageData ratioPopup = frame();
            tapInside(LOOTABLE_TITLE);
            sleepTask(500);
            tapInside(OWNER_ROW_ARROW);
            sleepTask(1_000);
            List<RawImageData> troopFrames = new ArrayList<>();
            while (troopFrames.size() < MAX_TROOP_FRAMES) {
                RawImageData frame = frame();
                troopFrames.add(frame);
                if (reader.isEndOfTroops(frame)) {
                    break;
                }
                swipe(SWIPE_FROM, SWIPE_TO, 700);
                sleepTask(600);
            }
            Optional<ScoutReport> report = reader.read(target, page, ratioPopup, troopFrames);
            if (report.isEmpty()) {
                logWarning(line("The report for " + target + " did not add up, so it was left out; "
                        + snapshot("report") + "."));
            } else {
                logInfo(line("Read the report for " + target + ": " + report.get().total().middle() + " troops."));
            }
            return report;
        }

        @Override
        public void nextPage() {
            tapInside(NEXT_ARROW);
            sleepTask(600);
        }
    }
}
