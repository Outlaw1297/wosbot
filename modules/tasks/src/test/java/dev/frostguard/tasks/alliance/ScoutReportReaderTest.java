package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AreaData;
import dev.frostguard.api.domain.RawImageData;
import dev.frostguard.tasks.alliance.ScoutReport.Count;
import dev.frostguard.tasks.alliance.ScoutReport.Tier;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutReport.Troops;

/** The texts are what OCR returned for real reports, with made-up player names. */
class ScoutReportReaderTest {

    private static final RawImageData PAGE = RawImageData.capture(new byte[4], 1, 1, 32);
    private static final RawImageData POPUP = RawImageData.capture(new byte[4], 1, 1, 32);
    private static final RawImageData TROOPS = RawImageData.capture(new byte[4], 1, 1, 32);
    private static final ScoutTarget TARGET = new ScoutTarget(512, 640, "Target");

    private final Map<AreaData, String> page = new HashMap<>();
    private final Map<AreaData, String> popup = new HashMap<>();
    private final Map<AreaData, String> troops = new HashMap<>();
    private final ScoutReportReader reader = new ScoutReportReader((frame, area, settings) ->
            (frame == PAGE ? page : frame == POPUP ? popup : troops).getOrDefault(area, ""));

    @BeforeEach
    void setUp() {
        page.put(ScoutReportReader.POSITION, "#1000 X:512 Y:640");
        page.put(ScoutReportReader.POWER, "839.1M");
        page.put(ScoutReportReader.TOTAL, ",3.6M");
        popup.put(ScoutReportReader.SHARES.get(0), "39.42%");
        popup.put(ScoutReportReader.SHARES.get(1), "21.94%");
        popup.put(ScoutReportReader.SHARES.get(2), "38.62%");
        troops.put(ScoutReportReader.TROOP_COLUMNS.get(0),
                "Gear DetailsPECHelios Infantry1.4MHelios Marksman1.4MStatiE, Attacks Defensey Lethality)");
        troops.put(ScoutReportReader.TROOP_COLUMNS.get(1), "Helios Lancer803,294Hardy Infantry1,000+2169.2%");
        troops.put(ScoutReportReader.STATS, "Infantry Attack +2169.2%nfantry Defense +2167.4%Lancer Health +1015.3%");
    }

    @Test
    void readsAReport() {
        ScoutReport report = read().orElseThrow();

        assertEquals(List.of(Tier.HELIOS, Tier.HELIOS, Tier.HELIOS, Tier.HARDY),
                report.troops().stream().map(Troops::tier).toList());
        assertEquals(Map.of("Infantry Attack", 2169.2, "Infantry Defense", 2167.4, "Lancer Health", 1015.3),
                report.statBonuses());
        assertEquals("839.1M", report.power());
        assertFalse(report.reinforced());
        assertEquals(Optional.of(new ScoutTarget(512, 640, "")), reader.position(PAGE));
    }

    @Test
    void rejectsAReportWithAnUnreadablePart() {
        for (Map<AreaData, String> part : List.of(page, popup, troops)) {
            Map<AreaData, String> complete = Map.copyOf(part);
            part.clear();
            assertTrue(read().isEmpty());
            part.putAll(complete);
        }
        assertTrue(read().isPresent());
    }

    @Test
    void ignoresThePercentagesOfAReinforcedCity() {
        page.put(ScoutReportReader.TOTAL, "2.6M");
        troops.put(ScoutReportReader.TROOP_COLUMNS.get(0),
                "Helios Infantry1.1MHelios Marksman1.0M[ABC]GuestStatiE; Attack");
        troops.put(ScoutReportReader.TROOP_COLUMNS.get(1), "Helios Lancer480,9234 177,710 D+2110.5%");

        ScoutReport report = read().orElseThrow();

        assertTrue(report.reinforced());
        assertEquals(new Count(480_923, 480_923), report.troops().get(1).count());
    }

    @Test
    void readsACityWithoutTroops() {
        page.put(ScoutReportReader.TOTAL, "0");
        ScoutReportReader.SHARES.forEach(share -> popup.put(share, "0%"));
        troops.clear();

        assertEquals(new Count(0, 0), read().orElseThrow().total());
    }

    @Test
    void readsTroopLinesDespiteCommonMisreadings() {
        assertEquals(List.of(line(Tier.ELITE, TroopType.MARKSMAN, 8_788), line(Tier.SENIOR, TroopType.LANCER, 541),
                line(Tier.HARDY, TroopType.INFANTRY, 1_000), line(Tier.ROOKIE, TroopType.MARKSMAN, 300)),
                ScoutReportReader.parseColumn("Elite Marksman8.788Senior LancerS541Mardy inrantry1,000"
                        + "Rookie Marksman3004 177,710 D7"));
        assertEquals(Optional.of(new Count(1_200_000, 1_299_999)), ScoutReportReader.count("12M"));
    }

    @Test
    void skipsALineWhoseCountIsCutOffOrLostItsComma() {
        assertEquals(List.of(), ScoutReportReader.parseColumn("Elite MarksmanAD ING"));
        assertEquals(List.of(), ScoutReportReader.parseColumn("Brave Infantry1N 179"));
        assertEquals(List.of(), ScoutReportReader.parseColumn("Senior Marksman1309Trained"));
    }

    @Test
    void recognizesAScoutStoppedByAShield() {
        page.clear();
        page.put(ScoutReportReader.FAILURE, "Scouting failed due to target's Protection Shield!");

        assertTrue(reader.isFailure(PAGE));
        assertTrue(reader.position(PAGE).isEmpty());
    }

    private Optional<ScoutReport> read() {
        return reader.read(TARGET, PAGE, POPUP, List.of(TROOPS));
    }

    private static Troops line(Tier tier, TroopType type, long count) {
        return new Troops(tier, type, new Count(count, count));
    }
}
