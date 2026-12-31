package dev.frostguard.engine.schedule;

/** Why a profile may pass ordinary waiters in the emulator slot queue, lowest first. */
public enum SlotUrgency {
    NONE(""),
    CITY_SHIELD("city shield"),
    /** A trap lasts 30 minutes and cannot be made up later, so it goes before a shield renewal. */
    BEAR_TRAP("Bear Trap");

    private final String label;

    SlotUrgency(String label) {
        this.label = label;
    }

    public boolean urgent() {
        return this != NONE;
    }

    public String label() {
        return label;
    }

    /**
     * Live urgency of one profile. Called while the slot lock is held, so implementations
     * must be quick and must not wait for a lock that another thread holds while asking for a slot.
     */
    public interface Source {
        Source NONE = new Source() {
            @Override
            public SlotUrgency current() {
                return SlotUrgency.NONE;
            }

            @Override
            public void granted(SlotUrgency urgency) {
            }
        };

        SlotUrgency current();

        /** The profile received a slot from the queue with this urgency. */
        void granted(SlotUrgency urgency);
    }
}
