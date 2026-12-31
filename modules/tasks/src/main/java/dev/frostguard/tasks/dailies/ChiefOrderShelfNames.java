package dev.frostguard.tasks.dailies;

import java.util.Locale;

import dev.frostguard.tasks.dailies.ChiefOrderRoutine.ChiefOrderType;

/** Matches a Chief Order nameplate reading to the level-paired orders. */
final class ChiefOrderShelfNames {

    private ChiefOrderShelfNames() {
    }

    static boolean mentionsFestivities(String reading) {
        return normalize(reading).contains("festivit");
    }

    static boolean namesAnyOrder(String reading) {
        if (mentionsFestivities(reading)) {
            return true;
        }
        for (ChiefOrderType order : ChiefOrderType.values()) {
            if (mentions(reading, order)) {
                return true;
            }
        }
        return false;
    }

    /** True only when the reading names a known order other than {@code order}. */
    static boolean namesOtherOrder(String reading, ChiefOrderType order) {
        return !mentions(reading, order) && namesAnyOrder(reading);
    }

    static boolean mentions(String reading, ChiefOrderType order) {
        String normalized = normalize(reading);
        return switch (order) {
            case CRUNCH_TIME -> normalized.contains("crunch");
            case URGENT_MOBILIZATION -> normalized.contains("urgent");
            case COMPREHENSIVE_CARE -> normalized.contains("comprehen");
            case DOUBLE_TIME -> normalized.contains("double");
            case ADVANCED_TRAINING -> normalized.contains("advanced") || normalized.contains("training");
            case DAWN_ALLIANCE_COMMENDATION -> normalized.contains("dawn") || normalized.contains("commend");
            case RUSH_JOB -> normalized.contains("rush");
            case PRODUCTIVITY_DAY -> normalized.contains("productivity");
        };
    }

    private static String normalize(String reading) {
        return reading == null
                ? ""
                : reading.toLowerCase(Locale.ROOT).replaceAll("[^a-z]+", " ");
    }
}
