package dev.frostguard.tasks.city;

import java.util.Locale;

import dev.frostguard.api.configs.FlameTechStatEnum;
import dev.frostguard.api.configs.WarAcademySpecialSkillEnum;
import dev.frostguard.api.configs.WarAcademyTroopFocusEnum;

/**
 * Reads a War Academy dialog into troop, combat stat, and special-skill identity.
 * Fire Crystal titles use Helios; Flame Tech titles use Exalted or the named
 * middle skills Starfire, Indomitable Wall, Meridian Phalanx, and Solar Supremacy.
 */
final class WarAcademyNodeClassifier {

    record Node(
            WarAcademyTroopFocusEnum troop,
            FlameTechStatEnum stat,
            WarAcademySpecialSkillEnum special,
            String title) {
        boolean named() {
            return troop != null || stat != null || special != null;
        }
    }

    private WarAcademyNodeClassifier() {
    }

    static Node classify(String dialogText) {
        String normalized = normalize(dialogText);
        WarAcademySpecialSkillEnum special = specialOf(normalized);
        FlameTechStatEnum stat = special == null ? statOf(normalized) : null;
        return new Node(troopOf(normalized), stat, special, dialogText == null ? "" : dialogText.trim());
    }

    private static WarAcademySpecialSkillEnum specialOf(String normalized) {
        if (normalized.contains("starfire")) {
            return WarAcademySpecialSkillEnum.STARFIRE;
        }
        if (normalized.contains("indomitable wall")) {
            return WarAcademySpecialSkillEnum.INDOMITABLE_WALL;
        }
        if (normalized.contains("meridian phalanx")) {
            return WarAcademySpecialSkillEnum.MERIDIAN_PHALANX;
        }
        if (normalized.contains("solar supremacy")) {
            return WarAcademySpecialSkillEnum.SOLAR_SUPREMACY;
        }
        if (normalized.contains("healing cost")) {
            return WarAcademySpecialSkillEnum.HEALING_RESOURCE_COST;
        }
        if (normalized.contains("healing time")) {
            return WarAcademySpecialSkillEnum.HEALING_TIME;
        }
        if (normalized.contains("training cost") || titleContainsTraining(normalized)) {
            return WarAcademySpecialSkillEnum.TRAINING_COST;
        }
        if (normalized.contains("first aid")) {
            return WarAcademySpecialSkillEnum.HEALING_TIME;
        }
        if (normalized.contains("healing") && !normalized.contains("attack")
                && !normalized.contains("defense") && !normalized.contains("health")) {
            return WarAcademySpecialSkillEnum.HEALING_RESOURCE_COST;
        }
        return null;
    }

    private static boolean titleContainsTraining(String normalized) {
        return normalized.contains("infantry training")
                || normalized.contains("marksman training")
                || normalized.contains("lancer training");
    }

    private static FlameTechStatEnum statOf(String normalized) {
        if (normalized.contains("lethality")) {
            return FlameTechStatEnum.LETHALITY;
        }
        if (normalized.contains("attack")) {
            return FlameTechStatEnum.ATTACK;
        }
        if (normalized.contains("defense")) {
            return FlameTechStatEnum.DEFENSE;
        }
        if (normalized.contains("health")) {
            return FlameTechStatEnum.HEALTH;
        }
        return null;
    }

    private static WarAcademyTroopFocusEnum troopOf(String normalized) {
        if (normalized.contains("marksman") || normalized.contains("starfire")) {
            return WarAcademyTroopFocusEnum.MARKSMAN;
        }
        if (normalized.contains("lancer") || normalized.contains("meridian phalanx")) {
            return WarAcademyTroopFocusEnum.LANCER;
        }
        if (normalized.contains("infantry") || normalized.contains("indomitable wall")) {
            return WarAcademyTroopFocusEnum.INFANTRY;
        }
        return null;
    }

    private static String normalize(String dialogText) {
        return dialogText == null
                ? ""
                : dialogText.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }
}
