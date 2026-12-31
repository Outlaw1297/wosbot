package dev.frostguard.api.configs;

/** How an account chooses between the two Bear Traps. */
public enum BearTrapChoiceEnum {
    SELECTED("Only the selected trap",
            "Always plays the selected trap."),
    FALLBACK("Selected trap, fall back to the other",
            "Waits for the selected trap. Plays the other one only when the selected trap is full or was missed."),
    AUTO("Auto: whichever trap comes first",
            "Plays the next trap that has room, without waiting for the selected one.");

    private final String label;
    private final String description;

    BearTrapChoiceEnum(String label, String description) {
        this.label = label;
        this.description = description;
    }

    public String description() {
        return description;
    }

    public boolean flexible() {
        return this != SELECTED;
    }

    public static BearTrapChoiceEnum parse(String value) {
        for (BearTrapChoiceEnum choice : values()) {
            if (choice.name().equalsIgnoreCase(value == null ? "" : value.trim())) {
                return choice;
            }
        }
        return SELECTED;
    }

    @Override
    public String toString() {
        return label;
    }
}
