package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.RawImageData;

/** Reads one real report from its saved pages. */
class ScoutReportPagesTest {

    private static final ScoutTarget TARGET = new ScoutTarget(1, 2, "");

    private final ScoutReportReader reader = new ScoutReportReader(ScoutFrames::text);
    private final RawImageData page = ScoutFrames.frame("report-page");
    private final RawImageData ratio = ScoutFrames.frame("report-ratio");
    private final RawImageData middle = ScoutFrames.frame("report-troops-middle");
    private final RawImageData end = ScoutFrames.frame("report-troops-end");

    @Test
    void readsEveryTroopAndNarrowsTheTotal() {
        ScoutReport report = reader.read(TARGET, page, ratio, List.of(middle, end)).orElseThrow();

        Map<String, Long> troops = report.troops().stream().collect(Collectors.toMap(
                line -> line.tier() + " " + line.type(), line -> line.count().middle()));
        assertEquals(Map.of("APEX INFANTRY", 503_477L, "APEX LANCER", 421_826L, "APEX MARKSMAN", 618_217L,
                "HARDY INFANTRY", 1_000L, "HARDY LANCER", 1_000L, "HARDY MARKSMAN", 1_000L,
                "ROOKIE INFANTRY", 300L, "ROOKIE LANCER", 300L, "ROOKIE MARKSMAN", 300L), troops);
        assertEquals(1_547_420L, report.total().middle());
        assertEquals("327.5M", report.power());
        assertFalse(report.reinforced());
        assertEquals(12, report.statBonuses().size());
        assertEquals(1078.5, report.statBonuses().get("Infantry Attack"));
        assertEquals(423.6, report.statBonuses().get("Marksman Health"));
    }

    @Test
    void rejectsAReportWithAMissingPage() {
        assertEquals(Optional.empty(), reader.read(TARGET, page, ratio, List.of(page)));
        assertTrue(reader.read(TARGET, page, ratio, List.of(end)).isEmpty());
    }

    @Test
    void knowsTheKindsOfPages() {
        RawImageData failure = ScoutFrames.frame("report-shield-raised");
        RawImageData battle = ScoutFrames.frame("report-battle");

        assertTrue(reader.infoButton(page).isPresent());
        assertTrue(reader.infoButton(battle).isEmpty());
        assertTrue(reader.infoButton(failure).isEmpty());
        assertTrue(reader.isFailure(failure));
        assertFalse(reader.isFailure(battle));
        assertTrue(reader.isBattle(battle));
        assertFalse(reader.isBattle(page));
        assertEquals(Optional.of(new ScoutTarget(537, 354, "")), reader.position(ScoutFrames.frame("report-position")));
    }

    @Test
    void readsWhenAPageArrived() {
        assertEquals(Optional.of(LocalTime.of(11, 39, 54)), reader.time(page));
        assertEquals(Optional.of(LocalTime.of(11, 36, 4)), reader.time(ScoutFrames.frame("report-shield-raised")));
        assertEquals(Optional.of(LocalTime.of(11, 30, 39)), reader.time(ScoutFrames.frame("report-battle")));
        assertEquals(Optional.empty(), reader.time(end));
    }

    @Test
    void findsTheEndOfTheTroopList() {
        assertFalse(reader.isEndOfTroops(middle));
        assertTrue(reader.isEndOfTroops(end));
    }
}
