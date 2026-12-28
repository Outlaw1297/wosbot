package dev.frostguard.tasks.pets;

import java.time.LocalDateTime;

/** Decides what a missing Pets button on Home means. */
enum PetsMenuAccess {
    OPENED,
    UNAVAILABLE,
    UNKNOWN;

    static final int UNKNOWN_RETRY_MINUTES = 5;

    static PetsMenuAccess classify(boolean petsButtonFound, boolean homeHudVisible) {
        if (petsButtonFound) {
            return OPENED;
        }
        return homeHudVisible ? UNAVAILABLE : UNKNOWN;
    }

    LocalDateTime nextCheck(LocalDateTime now, LocalDateTime dailyReset) {
        return this == UNAVAILABLE ? dailyReset : now.plusMinutes(UNKNOWN_RETRY_MINUTES);
    }
}
