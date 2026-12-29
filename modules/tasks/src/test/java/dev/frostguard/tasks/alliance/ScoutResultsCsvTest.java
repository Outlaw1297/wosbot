package dev.frostguard.tasks.alliance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.tasks.alliance.AllianceScoutRuns.CityResult;
import dev.frostguard.tasks.alliance.ScoutReport.Count;
import dev.frostguard.tasks.alliance.ScoutReport.Tier;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutReport.Troops;

class ScoutResultsCsvTest {

    private static final ScoutTarget CITY = new ScoutTarget(100, 200, "City");
    private static final ScoutReport REPORT = new ScoutReport(CITY, "327.5M", new Count(1_500, 1_600), true, Map.of(),
            List.of(new Troops(Tier.EXALTED, TroopType.LANCER, new Count(1_200, 1_200)),
                    new Troops(Tier.ROOKIE, TroopType.INFANTRY, new Count(300, 300))),
            Map.of("Infantry Attack", 1078.5));

    private static String cell(String csv, String column) {
        String[] lines = csv.split("\r\n");
        return lines[1].split(";", -1)[List.of(lines[0].split(";")).indexOf(column)];
    }

    @Test
    void writesEveryLevelAndBonusInItsColumn() {
        String csv = ScoutResultsCsv.text(List.of(new CityResult(CITY, "Scouted", "2026-01-02 03:04:05", REPORT)));

        assertEquals("City", cell(csv, "Name"));
        assertEquals("200", cell(csv, "Y"));
        assertEquals("1550", cell(csv, "Troops"));
        assertEquals("50", cell(csv, "Margin"));
        assertEquals("yes", cell(csv, "Reinforced"));
        assertEquals("1200", cell(csv, "Lancer"));
        assertEquals("1200", cell(csv, "T12 Lancer"));
        assertEquals("300", cell(csv, "T1 Infantry"));
        assertEquals("0", cell(csv, "T10 Marksman"));
        assertEquals("1078.5", cell(csv, "Infantry Attack %"));
        assertEquals("", cell(csv, "Marksman Health %"));
    }

    @Test
    void keepsACityWithoutAReport() {
        String csv = ScoutResultsCsv.text(List.of(new CityResult(CITY, "Shielded", "", null)));

        assertTrue(csv.endsWith("\r\nCity;100;200;Shielded;\r\n"), csv);
    }

    @Test
    void defusesNamesThatASpreadsheetWouldRun() {
        ScoutTarget formula = new ScoutTarget(1, 2, "=1;\"2\"");

        String csv = ScoutResultsCsv.text(List.of(new CityResult(formula, "Shielded", "", null)));

        assertTrue(csv.contains("\r\n\"'=1;\"\"2\"\"\";1;2;"), csv);
    }

    @Test
    void leavesNoUnfinishedFileBehind(@TempDir Path folder) throws IOException {
        Path file = folder.resolve("new").resolve("results.csv");

        ScoutResultsCsv.write(file, List.of(new CityResult(CITY, "Shielded", "", null)));

        assertTrue(Files.readString(file).startsWith("\uFEFFName;X;Y;"));
        try (var files = Files.list(file.getParent())) {
            assertEquals(List.of(file), files.toList());
        }
    }
}
