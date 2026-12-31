package dev.frostguard.engine.schedule;

import dev.frostguard.api.domain.AccountDescriptor;

// Represents a worker thread waiting in the emulator device-slot queue.
public class QueuedEmulatorTask implements Comparable<QueuedEmulatorTask> {

    final Thread workerThread;
    final Long schedulingPriority;
    final Long arrivalTimestampNs;
    final Long associatedProfileId;
    final String targetDeviceIndex;
    final String profileName;
    final AccountDescriptor profile;
    final long turnOrder;
    final SlotUrgency.Source urgencySource;
    // Changed only through EmulatorSlotQueue, which keeps its order consistent.
    SlotUrgency urgency = SlotUrgency.NONE;

    public QueuedEmulatorTask(Thread workerThread, AccountDescriptor profile, long turnOrder) {
        this(workerThread, profile, turnOrder, SlotUrgency.Source.NONE);
    }

    QueuedEmulatorTask(Thread workerThread, AccountDescriptor profile, long turnOrder,
            SlotUrgency.Source urgencySource) {
        this.workerThread = workerThread;
        this.schedulingPriority = profile.getPriority() == null ? 0L : profile.getPriority();
        this.profile = profile;
        this.associatedProfileId = profile.getId();
        this.arrivalTimestampNs = System.nanoTime();
        this.targetDeviceIndex = profile.getEmulatorNumber();
        this.profileName = profile.getName();
        this.turnOrder = turnOrder;
        this.urgencySource = urgencySource == null ? SlotUrgency.Source.NONE : urgencySource;
    }

    // Urgent work goes first. Every release gets its own turn number, so urgency added to
    // the profile priority never changed the order once profiles had run (30 Dec 2026).
    // Otherwise a profile that already finished a turn waits behind profiles that have not.
    // Equal turns keep the higher profile priority first, then arrival time.
    @Override
    public int compareTo(QueuedEmulatorTask other) {
        int byUrgency = other.urgency.compareTo(this.urgency);
        if (byUrgency != 0) return byUrgency;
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

    public SlotUrgency getUrgency() {
        return urgency;
    }
}
