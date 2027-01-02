package dev.frostguard.api.configs;

/**
 * Named War Academy skills in the middle of each troop tree: healing cost,
 * healing time, training cost, and the unique named nodes such as Starfire.
 */
public enum WarAcademySpecialSkillEnum implements PrioritizableItemData {
    STARFIRE("starfire", "Marksman Starfire"),
    HEALING_RESOURCE_COST("healing-cost", "Healing Resource Cost"),
    HEALING_TIME("healing-time", "Healing Time"),
    TRAINING_COST("training-cost", "Training Cost"),
    INDOMITABLE_WALL("indomitable-wall", "Indomitable Wall"),
    MERIDIAN_PHALANX("meridian-phalanx", "Meridian Phalanx"),
    SOLAR_SUPREMACY("solar-supremacy", "Solar Supremacy");

    private final String key;
    private final String caption;

    WarAcademySpecialSkillEnum(String key, String caption) {
        this.key = key;
        this.caption = caption;
    }

    @Override
    public String configKey() {
        return key;
    }

    @Override
    public String label() {
        return caption;
    }

    public static WarAcademySpecialSkillEnum fromKey(String identifier) {
        if (identifier == null) {
            return null;
        }
        for (WarAcademySpecialSkillEnum value : values()) {
            if (value.matchesKey(identifier) || value.caption.equalsIgnoreCase(identifier)) {
                return value;
            }
        }
        return null;
    }
}
