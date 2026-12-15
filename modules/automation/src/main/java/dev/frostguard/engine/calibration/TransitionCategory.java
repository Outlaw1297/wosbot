package dev.frostguard.engine.calibration;

/**
 * Recognition transition categories tracked independently per device.
 * Each category models how long the UI takes to become recognizable, never
 * how long a task chooses to wait for game mechanics or cooldowns.
 */
public enum TransitionCategory {
    SIDEBAR_OPEN(250L, 120L, 1_500L),
    MENU_TRANSITION(350L, 150L, 2_500L),
    DIALOG_DISMISS(200L, 100L, 1_500L),
    SCENE_SWITCH(600L, 250L, 4_000L),
    TEMPLATE_POLL(150L, 80L, 1_200L);

    private final long defaultSettleMs;
    private final long minSettleMs;
    private final long maxSettleMs;

    TransitionCategory(long defaultSettleMs, long minSettleMs, long maxSettleMs) {
        this.defaultSettleMs = defaultSettleMs;
        this.minSettleMs = minSettleMs;
        this.maxSettleMs = maxSettleMs;
    }

    public long defaultSettleMs() {
        return defaultSettleMs;
    }

    public long clampSettleMs(long candidateMs) {
        return Math.max(minSettleMs, Math.min(maxSettleMs, candidateMs));
    }
}
