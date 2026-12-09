package dev.frostguard.api.configs;

import java.time.Duration;
import java.util.Locale;

/**
 * Selectable consumable shield durations from City Bonus → Wars → Shield.
 * Excludes the rechargeable Protection Shield.
 */
public enum CityShieldDurationEnum {
    HOURS_2(2, "2h"),
    HOURS_8(8, "8h"),
    HOURS_12(12, "12h"),
    HOURS_24(24, "24h"),
    HOURS_72(72, "72h");

    private final int hours;
    private final String label;

    CityShieldDurationEnum(int hours, String label) {
        this.hours = hours;
        this.label = label;
    }

    public int hours() {
        return hours;
    }

    public String label() {
        return label;
    }

    public Duration duration() {
        return Duration.ofHours(hours);
    }

    /** OCR / UI title fragment such as {@code 2h Shield}. */
    public String catalogTitle() {
        return label + " Shield";
    }

    public static CityShieldDurationEnum fromConfig(String raw) {
        if (raw == null || raw.isBlank()) {
            return HOURS_8;
        }
        String normalized = raw.trim().toLowerCase(Locale.ROOT).replace(" ", "");
        for (CityShieldDurationEnum value : values()) {
            if (value.label.equalsIgnoreCase(normalized)
                    || value.name().equalsIgnoreCase(raw.trim())
                    || (normalized.endsWith("h") && normalized.equals(value.hours + "h"))) {
                return value;
            }
        }
        return HOURS_8;
    }
}
