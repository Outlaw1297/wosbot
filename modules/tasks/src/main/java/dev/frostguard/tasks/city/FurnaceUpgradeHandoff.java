package dev.frostguard.tasks.city;

/**
 * When Prioritise Furnace is selected, a free construction queue is checked
 * before the furnace. The furnace is tried only while a queue is idle. If that
 * upgrade does not start, the same free queue is used for the left-sidebar
 * building upgrades. A busy queue waits; the furnace is not opened, because it
 * is not on screen and the search would fail.
 */
final class FurnaceUpgradeHandoff {

    enum Outcome {
        STARTED,
        SIDEBAR,
        WAIT
    }

    private FurnaceUpgradeHandoff() {
    }

    static Outcome decide(boolean furnaceStarted, boolean queueAvailable) {
        if (furnaceStarted) {
            return Outcome.STARTED;
        }
        if (queueAvailable) {
            return Outcome.SIDEBAR;
        }
        return Outcome.WAIT;
    }
}
