package dev.frostguard.tasks.city;

/**
 * When Prioritise Furnace is selected, a free construction queue is checked
 * before the furnace. The furnace is tried only while a queue is idle. If that
 * upgrade does not start, the same free queue is used for the left-sidebar
 * building upgrades. A busy queue waits; the furnace is not opened, because it
 * is not on screen and the search would fail. Unreadable queues do not block
 * the visit: the furnace is skipped and the left-sidebar upgrades read the
 * queues themselves.
 */
final class FurnaceUpgradeHandoff {

    enum Outcome {
        STARTED,
        SIDEBAR,
        WAIT
    }

    private FurnaceUpgradeHandoff() {
    }

    static Outcome decide(boolean furnaceStarted, boolean queueAvailable, boolean queuesUnreadable) {
        if (furnaceStarted) {
            return Outcome.STARTED;
        }
        if (queueAvailable || queuesUnreadable) {
            return Outcome.SIDEBAR;
        }
        return Outcome.WAIT;
    }
}
