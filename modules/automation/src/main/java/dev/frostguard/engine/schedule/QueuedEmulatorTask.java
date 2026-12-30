package dev.frostguard.engine.schedule;

import dev.frostguard.api.domain.AccountDescriptor;

// Represents a worker thread waiting in the emulator device-slot queue.
// Entries are ordered by descending priority; ties are broken by arrival time.
public class QueuedEmulatorTask implements Comparable<QueuedEmulatorTask> {

    final Thread workerThread;
    final Long schedulingPriority;
    final Long arrivalTimestampNs;
    final Long associatedProfileId;
    final String targetDeviceIndex;
    final AccountDescriptor profile;
    final long turnOrder;

    public QueuedEmulatorTask(Thread workerThread, AccountDescriptor profile, long turnOrder) {
        this.workerThread = workerThread;
        long base = profile.getPriority() == null ? 0L : profile.getPriority();
        // Near-expiry city shield and priority Bear Trap accounts jump the slot queue.
        this.schedulingPriority = base
                + CityShieldSchedule.slotPriorityBoost(profile)
                + BearTrapParticipationSchedule.slotPriorityBoost(profile);
        this.profile = profile;
        this.associatedProfileId = profile.getId();
        this.arrivalTimestampNs = System.nanoTime();
        this.targetDeviceIndex = profile.getEmulatorNumber();
        this.turnOrder = turnOrder;
    }

    // A profile that already finished a turn waits behind profiles that have not.
    // Equal turns keep the higher profile priority first, then arrival time.
    @Override
    public int compareTo(QueuedEmulatorTask other) {
        int byTurn = Long.compare(this.turnOrder, other.turnOrder);
        if (byTurn != 0) return byTurn;
        int byPriority = Long.compare(other.schedulingPriority, this.schedulingPriority);
        if (byPriority != 0) return byPriority;
        return Long.compare(this.arrivalTimestampNs, other.arrivalTimestampNs);
    }

    public Long getProfileId() {
        return associatedProfileId;
    }

    public Thread getThread() {
        return workerThread;
    }

    public AccountDescriptor getProfile() {
        return profile;
    }

    public String getEmulatorNumber() {
        return targetDeviceIndex;
    }
}
