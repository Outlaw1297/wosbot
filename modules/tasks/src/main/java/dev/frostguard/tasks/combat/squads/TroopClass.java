package dev.frostguard.tasks.combat.squads;

import java.util.Locale;
import java.util.Optional;

/** A squad holds at most one hero of each class. */
enum TroopClass {

    INFANTRY("nfantry"),
    LANCER("ancer"),
    MARKSMAN("arksman");

    private final String nameEnd;

    TroopClass(String nameEnd) {
        this.nameEnd = nameEnd;
    }

    /** Finds the class in a troop name such as "Helios Marksman". The first letter can be misread. */
    static Optional<TroopClass> ofTroop(String name) {
        String text = name.toLowerCase(Locale.ROOT);
        for (TroopClass troopClass : values()) {
            if (text.contains(troopClass.nameEnd)) {
                return Optional.of(troopClass);
            }
        }
        return Optional.empty();
    }
}
