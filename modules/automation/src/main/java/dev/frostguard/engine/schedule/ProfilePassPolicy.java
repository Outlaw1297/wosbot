package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * One profile visit runs each task that is already due, then frees the emulator.
 * A later retry waits for the next visit instead of holding the slot.
 *
 * <p>Closing the emulator is not free: a MuMu boot takes about a minute, leaks threads in
 * MuMuNxMain, and a boot right after a close sometimes never renders. So when the emulator
 * will be needed again within {@link #DEVICE_REUSE_WINDOW} by this profile or a profile on
 * the same emulator, the device is kept for that work instead of closed and relaunched.
 */
final class ProfilePassPolicy {

    /** Longer than a MuMu boot plus game start, so a reuse is never slower than a relaunch. */
    static final Duration DEVICE_REUSE_WINDOW = Duration.ofMinutes(2);

    private ProfilePassPolicy() { }

    static boolean yieldSlot(boolean taskRanThisTick, boolean taskStillDue, boolean anotherProfileEnabled) {
        return !taskRanThisTick && !taskStillDue && anotherProfileEnabled;
    }

    static boolean dueWithinReuseWindow(LocalDateTime scheduledAt, LocalDateTime now) {
        return scheduledAt != null && now != null && !scheduledAt.isAfter(now.plus(DEVICE_REUSE_WINDOW));
    }

    /**
     * A finished visit keeps the emulator for this profile's own next task when that task is due
     * within the reuse window, no same-emulator profile is already overdue or due earlier, and no
     * other emulator needs the global slot.
     *
     * @param ownNextTaskAt this profile's next non-Initialize task, or null
     * @param earliestPeerTaskAt the earliest non-Initialize task due within the window on another
     *        profile of the same emulator, or null
     */
    static boolean keepDeviceForOwnTask(LocalDateTime ownNextTaskAt, LocalDateTime earliestPeerTaskAt,
            boolean overduePeer, boolean otherEmulatorDemand, LocalDateTime now) {
        if (overduePeer || otherEmulatorDemand || !dueWithinReuseWindow(ownNextTaskAt, now)) {
            return false;
        }
        return earliestPeerTaskAt == null || !earliestPeerTaskAt.isBefore(ownNextTaskAt);
    }
}
