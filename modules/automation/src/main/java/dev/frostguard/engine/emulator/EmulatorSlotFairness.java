package dev.frostguard.engine.emulator;

/**
 * Same-emulator character-switch handoff is an efficiency path. When other
 * emulators already need the global {@code MAX_RUNNING} lease — either as
 * queued waiters or as profiles with due work that have not acquired yet —
 * that handoff must not keep the lease inside one emulator clique.
 */
public final class EmulatorSlotFairness {

    private EmulatorSlotFairness() {
    }

    /**
     * Queue waiters are the strong signal. Due work on another emulator still
     * counts as demand so a profile that has not called {@code acquire} yet
     * cannot be starved by same-emulator handoff cycles.
     */
    public static boolean otherEmulatorDemand(boolean queueWaitersOnOtherEmulators,
                                              boolean dueWorkOnOtherEmulators) {
        return queueWaitersOnOtherEmulators || dueWorkOnOtherEmulators;
    }

    /**
     * @param overduePeerPresent true when a same-emulator sibling has due work
     * @param otherEmulatorDemand true when another emulator already needs the
     *        global lease (queued waiter or due work)
     */
    public static boolean allowSameEmulatorHandoff(boolean overduePeerPresent, boolean otherEmulatorDemand) {
        return overduePeerPresent && !otherEmulatorDemand;
    }
}
