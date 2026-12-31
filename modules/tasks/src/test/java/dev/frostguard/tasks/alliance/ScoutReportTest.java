package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import dev.frostguard.tasks.alliance.ScoutReport.Count;
import dev.frostguard.tasks.alliance.ScoutReport.Tier;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutReport.Troops;

/** The numbers come from real reports. */
class ScoutReportTest {

    @Test
    void readsACutOffCountAsARange() {
        assertEquals(Optional.of(new Count(1_600_000, 1_699_999)), Count.parse("1.6M"));
        assertEquals(Optional.of(new Count(803_294, 803_294)), Count.parse("803,294"));
        assertEquals(Optional.of(new Count(980, 980)), Count.parse("980"));
        assertEquals(Optional.empty(), Count.parse("803,29"));
        assertEquals(Optional.empty(), Count.parse("16M"));
        assertEquals(Optional.empty(), Count.parse(""));
    }

    @Test
    void narrowsCutOffCountsWithAnExactOneAndThePercentages() {
        ScoutReport report = report("3.6M", 3942, 2194, 3862,
                line(Tier.HELIOS, TroopType.INFANTRY, "1.4M"), line(Tier.HARDY, TroopType.INFANTRY, "1,000"),
                line(Tier.HELIOS, TroopType.LANCER, "803,294"), line(Tier.HELIOS, TroopType.MARKSMAN, "1.4M"))
                .reconciled().orElseThrow();

        assertEquals(3_660_500, report.total().middle(), 1_500);
        assertTrue(report.total().margin() < 1_000, "margin " + report.total().margin());
        assertEquals(1_442_000, report.troops().get(0).count().middle(), 1_500);
        assertEquals(new Count(803_294, 803_294), report.troops().get(2).count());
        assertEquals(1_414_000, report.countsByType().get(TroopType.MARKSMAN), 1_500);
    }

    @Test
    void keepsAWideMarginWhenNoCountIsExact() {
        ScoutReport report = report("3.4M", 3531, 3119, 3348, line(Tier.HELIOS, TroopType.INFANTRY, "1.2M"),
                line(Tier.HELIOS, TroopType.LANCER, "1.0M"), line(Tier.APEX, TroopType.MARKSMAN, "1.1M"))
                .reconciled().orElseThrow();

        assertTrue(report.total().margin() > 10_000);
        assertTrue(report.total().lowest() >= 3_400_000 && report.total().highest() < 3_500_000);
    }

    @Test
    void rejectsCountsThatDoNotFitThePercentages() {
        assertTrue(report("1.8M", 3006, 1418, 5574, line(Tier.EXALTED, TroopType.INFANTRY, "569,356"),
                line(Tier.EXALTED, TroopType.LANCER, "268,623"), line(Tier.EXALTED, TroopType.MARKSMAN, "1.0M"))
                .reconciled().isPresent());
        assertTrue(report("1.8M", 3006, 1418, 5574, line(Tier.EXALTED, TroopType.INFANTRY, "569,356"),
                line(Tier.EXALTED, TroopType.LANCER, "263,623"), line(Tier.EXALTED, TroopType.MARKSMAN, "1.0M"))
                .reconciled().isEmpty(), "one misread digit");
    }

    @Test
    void rejectsAReportWithAMissingTroopLine() {
        assertTrue(report("3.6M", 3942, 2194, 3862, line(Tier.HELIOS, TroopType.INFANTRY, "1.4M"),
                line(Tier.HELIOS, TroopType.LANCER, "803,294")).reconciled().isEmpty());
    }

    private static Troops line(Tier tier, TroopType type, String shown) {
        return new Troops(tier, type, Count.parse(shown).orElseThrow());
    }

    private static ScoutReport report(String total, int infantry, int lancers, int marksmen, Troops... troops) {
        return new ScoutReport(new ScoutTarget(512, 640, "Target"), "839.1M", Count.parse(total).orElseThrow(), false,
                Map.of(TroopType.INFANTRY, infantry, TroopType.LANCER, lancers, TroopType.MARKSMAN, marksmen),
                List.of(troops), Map.of());
    }
}
