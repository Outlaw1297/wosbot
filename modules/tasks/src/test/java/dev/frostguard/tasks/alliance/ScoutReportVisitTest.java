package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.alliance.ScoutReportVisit.Kind;
import dev.frostguard.tasks.alliance.ScoutReportVisit.Page;
import dev.frostguard.tasks.alliance.ScoutReportVisit.Result;

class ScoutReportVisitTest {

    private static final ScoutTarget FIRST = new ScoutTarget(100, 200, "First");
    private static final ScoutTarget SECOND = new ScoutTarget(101, 201, "Second");
    private static final Duration RUN = Duration.ofMinutes(10);

    private final List<Page> pages = new ArrayList<>();
    private final List<ScoutTarget> read = new ArrayList<>();
    private boolean opens = true;
    private int turned;

    private Result run() {
        return ScoutReportVisit.run(new ScoutReportVisit.Host() {
            @Override
            public boolean open() {
                return opens;
            }

            @Override
            public Page page() {
                return pages.get(Math.min(turned, pages.size() - 1));
            }

            @Override
            public Optional<ScoutReport> read(ScoutTarget target) {
                read.add(target);
                return Optional.empty();
            }

            @Override
            public void nextPage() {
                turned++;
            }
        }, List.of(FIRST, SECOND), RUN);
    }

    private void page(Kind kind, ScoutTarget position, String time) {
        pages.add(new Page(kind, position == null ? null : new ScoutTarget(position.x(), position.y(), ""),
                time == null ? null : LocalTime.parse(time)));
    }

    @Test
    void stopsWhenEveryScoutIsAccountedFor() {
        page(Kind.REPORT, SECOND, "11:09:00");
        page(Kind.OTHER, null, "11:08:00");
        page(Kind.REPORT, FIRST, "11:07:00");
        page(Kind.REPORT, FIRST, "11:06:00");

        assertEquals(Map.of(FIRST, Optional.empty(), SECOND, Optional.empty()), run().reports());
        assertEquals(List.of(SECOND, FIRST), read);
        assertEquals(2, turned);
    }

    @Test
    void countsAScoutThatAShieldStopped() {
        page(Kind.FAILURE, null, "11:09:00");
        page(Kind.REPORT, FIRST, "11:07:00");

        Result result = run();

        assertEquals(1, result.failures());
        assertEquals(Set.of(FIRST), result.reports().keySet());
        assertEquals(1, turned);
    }

    @Test
    void neverUsesAReportFromAnEarlierRun() {
        page(Kind.REPORT, SECOND, "00:05:00");
        page(Kind.REPORT, FIRST, "23:54:59");

        assertEquals(Set.of(SECOND), run().reports().keySet());
    }

    @Test
    void followsTheTimeAcrossMidnight() {
        page(Kind.REPORT, SECOND, "00:05:00");
        page(Kind.REPORT, FIRST, "23:55:00");

        assertEquals(2, run().reports().size());
    }

    @Test
    void ignoresAReportWithoutATime() {
        page(Kind.REPORT, FIRST, null);
        page(Kind.REPORT, SECOND, "11:09:00");
        page(Kind.OTHER, null, "10:00:00");

        assertEquals(Set.of(SECOND), run().reports().keySet());
    }

    @Test
    void ignoresCitiesOutsideThisRun() {
        page(Kind.REPORT, new ScoutTarget(300, 300, ""), "11:09:00");
        page(Kind.REPORT, FIRST, "11:08:00");
        page(Kind.REPORT, SECOND, "11:07:00");

        assertEquals(Set.of(FIRST, SECOND), run().reports().keySet());
    }

    @Test
    void endsOnTheLastPageAndAfterTooManyOthers() {
        page(Kind.REPORT, FIRST, "11:09:00");
        run();
        assertEquals(1, turned);

        pages.clear();
        turned = 0;
        page(Kind.OTHER, null, "11:09:00");
        assertTrue(run().reports().isEmpty());
        assertEquals(2 + ScoutReportVisit.OTHER_PAGES, turned);
    }

    @Test
    void reportsThatMailDidNotOpen() {
        opens = false;

        assertFalse(run().opened());
        assertTrue(read.isEmpty());
    }
}
