package dev.frostguard.tasks.alliance;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** A city to scout, named by its map coordinates. The name is only a label for the results. */
public record ScoutTarget(int x, int y, String name) {

    static final int MAP_SIZE = 1_200;

    private static final Pattern LINE = Pattern.compile(
            "^\\s*(?:X\\s*:\\s*)?(\\d{1,4})\\s*[,;\\s]\\s*(?:Y\\s*:\\s*)?(\\d{1,4})(?:\\s*[,;\\s]\\s*(.*?))?\\s*$",
            Pattern.CASE_INSENSITIVE);

    public record Parsed(List<ScoutTarget> targets, List<String> rejectedLines) {
    }

    /** Reads one city per line, such as {@code 512,640 Name} or {@code X:512 Y:640}. A repeated position counts once. */
    public static Parsed parse(String text) {
        Map<Long, ScoutTarget> targets = new LinkedHashMap<>();
        List<String> rejected = new ArrayList<>();
        for (String line : text == null ? new String[0] : text.split("\\R|\\|")) {
            if (line.isBlank()) {
                continue;
            }
            Matcher matcher = LINE.matcher(line);
            int x = matcher.matches() ? Integer.parseInt(matcher.group(1)) : MAP_SIZE;
            int y = matcher.matches() ? Integer.parseInt(matcher.group(2)) : MAP_SIZE;
            if (x >= MAP_SIZE || y >= MAP_SIZE) {
                rejected.add(line.strip());
                continue;
            }
            String name = matcher.group(3) == null ? "" : matcher.group(3).strip();
            targets.putIfAbsent((long) x * MAP_SIZE + y, new ScoutTarget(x, y, name));
        }
        return new Parsed(List.copyOf(targets.values()), List.copyOf(rejected));
    }

    boolean isSamePlace(ScoutTarget other) {
        return x == other.x && y == other.y;
    }

    @Override
    public String toString() {
        return name.isEmpty() ? x + "," + y : name + " (" + x + "," + y + ")";
    }
}
