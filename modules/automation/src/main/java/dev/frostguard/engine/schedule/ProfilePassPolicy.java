package dev.frostguard.engine.schedule;

/**
 * One profile visit runs each task that is already due, then frees the emulator.
 * A later retry waits for the next visit instead of holding the slot.
 */
final class ProfilePassPolicy {
    private ProfilePassPolicy() { }

    static boolean yieldSlot(boolean taskRanThisTick, boolean taskStillDue, boolean anotherProfileEnabled) {
        return !taskRanThisTick && !taskStillDue && anotherProfileEnabled;
    }
}
