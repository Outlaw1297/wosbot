package dev.frostguard.api.configs;

/**
 * Flame Tech combat stats on the four-node rows. Dialogs name the troop and
 * the stat, such as {@code Infantry Attack}.
 */
public enum FlameTechStatEnum implements PrioritizableItemData {
    ATTACK("attack", "Attack"),
    DEFENSE("defense", "Defense"),
    LETHALITY("lethality", "Lethality"),
    HEALTH("health", "Health");

    private final String key;
    private final String caption;

    FlameTechStatEnum(String key, String caption) {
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

    public static FlameTechStatEnum fromKey(String identifier) {
        if (identifier == null) {
            return null;
        }
        for (FlameTechStatEnum value : values()) {
            if (value.matchesKey(identifier) || value.caption.equalsIgnoreCase(identifier)) {
                return value;
            }
        }
        return null;
    }
}
