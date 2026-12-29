package dev.frostguard.tasks.alliance;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

import dev.frostguard.api.configs.ConfigurationKeyEnum;

/**
 * Kinds of shared Alliance Mobilization tasks an R4 or R5 may want off the board.
 * A task belongs to the first group whose words appear in its description, so the
 * order matters: "Use 1,800m of Speedups for Research (Gem Speedups excluded)"
 * is a speedup task, not a gem task.
 */
enum SharedMissionGroup {
    SPEEDUPS("speedups?", ConfigurationKeyEnum.MOBILIZATION_REFRESH_SPEEDUPS_BOOL),
    PURCHASES("top-? ?up|purchase|payments?", ConfigurationKeyEnum.MOBILIZATION_REFRESH_PURCHASES_BOOL),
    CHIEF_GEAR_AND_CHARMS("chief gear|charms?", ConfigurationKeyEnum.MOBILIZATION_REFRESH_CHIEF_GEAR_BOOL),
    HERO_GEAR("hero gear|essence stone", ConfigurationKeyEnum.MOBILIZATION_REFRESH_HERO_GEAR_BOOL),
    HERO_SHARDS("hero shard", ConfigurationKeyEnum.MOBILIZATION_REFRESH_HERO_SHARDS_BOOL),
    FIRE_CRYSTALS("fire crystal", ConfigurationKeyEnum.MOBILIZATION_REFRESH_FIRE_CRYSTALS_BOOL),
    PETS("pets?", ConfigurationKeyEnum.MOBILIZATION_REFRESH_PETS_BOOL),
    GATHERING("gather", ConfigurationKeyEnum.MOBILIZATION_REFRESH_GATHERING_BOOL),
    POLAR_TERROR("polar terrors?|rally|rallies", ConfigurationKeyEnum.MOBILIZATION_REFRESH_POLAR_TERROR_BOOL),
    BEASTS("beasts?", ConfigurationKeyEnum.MOBILIZATION_REFRESH_BEASTS_BOOL),
    TROOP_TRAINING("train|promote", ConfigurationKeyEnum.MOBILIZATION_REFRESH_TROOP_TRAINING_BOOL),
    /** Every usable OCR layout reads the game's "Gem(s)" as "Gens)". */
    GEMS("gems?|gens\\)", ConfigurationKeyEnum.MOBILIZATION_REFRESH_GEMS_BOOL);

    private final Pattern words;
    private final ConfigurationKeyEnum setting;

    SharedMissionGroup(String words, ConfigurationKeyEnum setting) {
        this.words = Pattern.compile("\\b(?:" + words + ")");
        this.setting = setting;
    }

    ConfigurationKeyEnum setting() {
        return setting;
    }

    /** Empty when the description names no known group; such a task is never refreshed. */
    static Optional<SharedMissionGroup> of(String description) {
        String text = description == null ? "" : description
                // OCR joins wrapped lines without a space, as in "TroopTraining".
                .replaceAll("(?<=\\p{Ll})(?=\\p{Lu})", " ")
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\s+", " ");
        for (SharedMissionGroup group : values()) {
            if (group.words.matcher(text).find()) {
                return Optional.of(group);
            }
        }
        return Optional.empty();
    }
}
