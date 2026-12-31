package dev.frostguard.tasks.alliance;

import java.time.Duration;
import java.time.LocalTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Walks through the war mail from the newest page back until every scout of this run is accounted for or the
 * pages are older than the run. Nothing is deleted or shared.
 */
final class ScoutReportVisit {

    /** Battles and scouts against this city share the list. */
    static final int OTHER_PAGES = 30;
    private static final Duration DAY = Duration.ofDays(1);

    private ScoutReportVisit() {
    }

    enum Kind {
        REPORT,
        /** The target raised its shield while the scout was on its way. The page names no city. */
        FAILURE,
        OTHER
    }

    /**
     * @param position the scouted city, or {@code null} for other pages
     * @param time the time of day the page shows, or {@code null} when it could not be read
     */
    record Page(Kind kind, ScoutTarget position, LocalTime time) {
    }

    interface Host {
        /** Opens the newest page of the war mail. */
        boolean open();

        Page page();

        /** Empty when the numbers of the open report do not fit together. */
        Optional<ScoutReport> read(ScoutTarget target);

        void nextPage();
    }

    /**
     * @param opened false when the war mail could not be opened
     * @param reports one entry per report found, empty when it could not be read
     * @param failures scouts that a shield stopped on the way
     */
    record Result(boolean opened, Map<ScoutTarget, Optional<ScoutReport>> reports, int failures) {
    }

    /** @param runTime time since before the first scout left. Older pages belong to earlier scouts */
    static Result run(Host host, List<ScoutTarget> sent, Duration runTime) {
        Map<ScoutTarget, Optional<ScoutReport>> reports = new LinkedHashMap<>();
        int failures = 0;
        if (!host.open()) {
            return new Result(false, reports, failures);
        }
        LocalTime newest = null;
        for (int pages = 0; pages < sent.size() + OTHER_PAGES; pages++) {
            Page page = host.page();
            if (page.time() != null) {
                newest = newest == null ? page.time() : newest;
                if (age(newest, page.time()).compareTo(runTime) > 0) {
                    break;
                }
                if (page.kind() == Kind.FAILURE) {
                    failures++;
                } else if (page.kind() == Kind.REPORT) {
                    Optional<ScoutTarget> target = sent.stream().filter(page.position()::isSamePlace).findFirst();
                    if (target.isPresent() && reports.containsKey(target.get())) {
                        // The last page has no next one, so it shows up again.
                        break;
                    }
                    target.ifPresent(city -> reports.put(city, host.read(city)));
                }
            }
            if (reports.size() + failures >= sent.size()) {
                break;
            }
            host.nextPage();
        }
        return new Result(true, reports, failures);
    }

    /** The pages run from new to old, so a later time of day belongs to the day before. */
    private static Duration age(LocalTime newest, LocalTime time) {
        Duration age = Duration.between(time, newest);
        return age.isNegative() ? age.plus(DAY) : age;
    }
}
