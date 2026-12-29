package dev.frostguard.tasks.alliance;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import dev.frostguard.tasks.alliance.AllianceScoutRuns.CityResult;
import dev.frostguard.tasks.alliance.ScoutReport.Tier;
import dev.frostguard.tasks.alliance.ScoutReport.TroopType;
import dev.frostguard.tasks.alliance.ScoutReport.Troops;

/** One line per city, laid out like the Game Data export so that spreadsheets open it directly. */
final class ScoutResultsCsv {

    private static final String SEPARATOR = ";";
    private static final String BYTE_ORDER_MARK = "\uFEFF";
    private static final List<String> BONUSES = List.of("Attack", "Defense", "Lethality", "Health");

    private ScoutResultsCsv() {
    }

    static void write(Path file, List<CityResult> results) throws IOException {
        Files.createDirectories(file.getParent());
        Path unfinished = file.resolveSibling(file.getFileName() + ".tmp");
        Files.writeString(unfinished, BYTE_ORDER_MARK + text(results), StandardCharsets.UTF_8);
        Files.move(unfinished, file, StandardCopyOption.REPLACE_EXISTING);
    }

    static String text(List<CityResult> results) {
        List<String> lines = new ArrayList<>();
        lines.add(header());
        results.forEach(result -> lines.add(line(result)));
        return String.join("\r\n", lines) + "\r\n";
    }

    private static String header() {
        List<String> cells = new ArrayList<>(List.of("Name", "X", "Y", "Result", "Sent at", "Power", "Troops",
                "Margin", "Reinforced"));
        for (TroopType type : TroopType.values()) {
            cells.add(name(type));
        }
        for (int level = Tier.values().length; level >= 1; level--) {
            for (TroopType type : TroopType.values()) {
                cells.add("T" + level + " " + name(type));
            }
        }
        bonusNames().forEach(bonus -> cells.add(bonus + " %"));
        return String.join(SEPARATOR, cells);
    }

    private static String line(CityResult result) {
        ScoutReport report = result.report();
        List<String> cells = new ArrayList<>(List.of(result.target().name(), String.valueOf(result.target().x()),
                String.valueOf(result.target().y()), result.outcome(), result.sentAt()));
        if (report != null) {
            cells.add(report.power());
            cells.add(String.valueOf(report.total().middle()));
            cells.add(String.valueOf(report.total().margin()));
            cells.add(report.reinforced() ? "yes" : "no");
            Map<TroopType, Long> byType = report.countsByType();
            byType.values().forEach(count -> cells.add(String.valueOf(count)));
            for (int level = Tier.values().length; level >= 1; level--) {
                for (TroopType type : TroopType.values()) {
                    cells.add(count(report, Tier.values()[level - 1], type));
                }
            }
            bonusNames().forEach(bonus -> cells.add(report.statBonuses().containsKey(bonus)
                    ? String.format(Locale.ROOT, "%.1f", report.statBonuses().get(bonus)) : ""));
        }
        return cells.stream().map(ScoutResultsCsv::escape).collect(Collectors.joining(SEPARATOR));
    }

    private static String count(ScoutReport report, Tier tier, TroopType type) {
        return report.troops().stream().filter(line -> line.tier() == tier && line.type() == type)
                .map(Troops::count).map(count -> String.valueOf(count.middle())).findFirst().orElse("0");
    }

    private static List<String> bonusNames() {
        List<String> names = new ArrayList<>();
        for (TroopType type : TroopType.values()) {
            BONUSES.forEach(bonus -> names.add(name(type) + " " + bonus));
        }
        return names;
    }

    private static String name(TroopType type) {
        return type.name().charAt(0) + type.name().substring(1).toLowerCase(Locale.ROOT);
    }

    /** Player names are free text, so a leading formula character is defused too. */
    private static String escape(String cell) {
        String safe = cell.matches("^[=+\\-@\\t].*") ? "'" + cell : cell;
        return safe.matches("(?s).*[;\"\\r\\n].*") ? '"' + safe.replace("\"", "\"\"") + '"' : safe;
    }
}
