package dev.frostguard.tasks.city;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class WarAcademyBadgeParser {

    private static final Pattern FRACTION = Pattern.compile("(\\d+)\\s*/\\s*(\\d+)");
    private static final Pattern SLASHLESS = Pattern.compile("(\\d{1,2})(3|10|15|20|50)");

    private WarAcademyBadgeParser() {
    }

    record Badge(int current, int maximum) {
        boolean incomplete() {
            return current < maximum;
        }
    }

    static boolean maxed(String text) {
        String normalized = text == null ? "" : text.toLowerCase(Locale.ROOT).replaceAll("[^a-z]", "");
        return normalized.contains("max");
    }

    static Optional<Badge> parse(String text) {
        if (text == null || maxed(text)) {
            return Optional.empty();
        }
        String normalized = text.replace('I', '1').replace('l', '1').replace(' ', '/');
        Matcher matcher = FRACTION.matcher(normalized);
        while (matcher.find()) {
            Optional<Badge> badge = badge(matcher.group(1), matcher.group(2));
            if (badge.isPresent()) {
                return badge;
            }
        }
        if (!normalized.contains("/")) {
            Matcher slashless = SLASHLESS.matcher(normalized.replaceAll("[^0-9]", ""));
            if (slashless.matches()) {
                return badge(slashless.group(1), slashless.group(2));
            }
        }
        return Optional.empty();
    }

    static boolean knownMaximum(int maximum) {
        return maximum == 3 || maximum == 10 || maximum == 15 || maximum == 20 || maximum == 50;
    }

    private static Optional<Badge> badge(String currentText, String maximumText) {
        int current = Integer.parseInt(currentText);
        int maximum = Integer.parseInt(maximumText);
        // A stray leading OCR digit can turn 2/10 into 72/10.
        if (current > maximum && current >= 10) {
            current = current % 10;
        }
        // Flame Tech uses 3 for the troop skills, 10 for healing/training,
        // 15 for Solar Supremacy, 20 for Molten I, and 50 for Molten II/III.
        if (!knownMaximum(maximum) || current > maximum) {
            return Optional.empty();
        }
        return Optional.of(new Badge(current, maximum));
    }
}
