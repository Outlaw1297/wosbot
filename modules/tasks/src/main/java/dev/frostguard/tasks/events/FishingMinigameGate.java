package dev.frostguard.tasks.events;

/** A fresh cast plays a dive before the pause HUD and hook are safe to track. */
final class FishingMinigameGate {
    static final long OPENING_HOLD_MS = 3_000;
    static final long OPENING_BUDGET_MS = 35_000;

    enum Action { HOLD, PLAY }

    private FishingMinigameGate() { }

    static Action afterCast(long elapsedMs, boolean pauseVisible, boolean hookVisible) {
        if (elapsedMs < OPENING_HOLD_MS) return Action.HOLD;
        if (pauseVisible && hookVisible) return Action.PLAY;
        return Action.HOLD;
    }
}
