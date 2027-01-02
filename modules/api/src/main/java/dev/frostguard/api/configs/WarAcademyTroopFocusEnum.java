package dev.frostguard.api.configs;

import java.util.Locale;

/**
 * War Academy troop-tree focus. Fire Crystal branches sit right, up, and down
 * from the center. Flame Tech uses the three Exalted tabs.
 */
public enum WarAcademyTroopFocusEnum {
    EVEN("Even/Auto"),
    INFANTRY("Infantry"),
    MARKSMAN("Marksman"),
    LANCER("Lancer");

    private final String label;

    WarAcademyTroopFocusEnum(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }

    public boolean matchesTroop(String troop) {
        return this != EVEN && troop != null && name().equalsIgnoreCase(troop.trim());
    }

    public static WarAcademyTroopFocusEnum fromConfig(String raw) {
        if (raw == null || raw.isBlank()) {
            return EVEN;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "").replace("/", "");
        for (WarAcademyTroopFocusEnum value : values()) {
            String label = value.label.toLowerCase(Locale.ROOT).replace(" ", "").replace("/", "");
            if (value.name().equalsIgnoreCase(raw.trim()) || label.equals(normalized)) {
                return value;
            }
        }
        return EVEN;
    }

    @Override
    public String toString() {
        return label;
    }
}
