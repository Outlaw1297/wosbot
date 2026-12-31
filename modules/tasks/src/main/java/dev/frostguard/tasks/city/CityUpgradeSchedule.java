package dev.frostguard.tasks.city;

import java.time.LocalDateTime;

/** Next city-upgrade visit from a training countdown and a busy construction slot. */
final class CityUpgradeSchedule {

    /** Owned items cannot cover Obtain more; wait for gather/missions instead of gem spend. */
    static final int RESOURCE_SHORTFALL_PARK_HOURS = 6;

    /** A missing building prerequisite rarely changes within minutes. */
    static final int PREREQUISITE_RETRY_HOURS = 2;

    static final int FOLLOW_CITY_UPGRADE_MINUTES = 5;

    private CityUpgradeSchedule() {
    }

    static LocalDateTime constructionRetry(LocalDateTime now, long minutesRemaining) {
        long wait = minutesRemaining > 30 ? minutesRemaining / 2 : minutesRemaining;
        return now.plusMinutes(wait);
    }

    static LocalDateTime earliest(LocalDateTime trainingHandoff, LocalDateTime constructionSlot) {
        return constructionSlot.isBefore(trainingHandoff) ? constructionSlot : trainingHandoff;
    }

    static LocalDateTime resourceShortfallPark(LocalDateTime now) {
        return now.plusHours(RESOURCE_SHORTFALL_PARK_HOURS);
    }

    /** Keeps the standalone furnace task just behind the City Upgrade visit that already covers it. */
    static LocalDateTime followCityUpgrade(LocalDateTime now, LocalDateTime cityUpgradeNext) {
        LocalDateTime base = cityUpgradeNext == null || cityUpgradeNext.isBefore(now) ? now : cityUpgradeNext;
        return base.plusMinutes(FOLLOW_CITY_UPGRADE_MINUTES);
    }

    static LocalDateTime prerequisiteRetry(LocalDateTime now) {
        return now.plusHours(PREREQUISITE_RETRY_HOURS);
    }
}
