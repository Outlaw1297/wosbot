package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Profiles waiting for an emulator slot, in the order they are served. Urgency is
 * re-evaluated while they wait, because a profile often joins long before its Bear Trap
 * or shield renewal becomes due. Not thread-safe; the owner guards it with its slot lock.
 */
public final class EmulatorSlotQueue {

    private static final Logger log = LoggerFactory.getLogger(EmulatorSlotQueue.class);
    static final Duration REFRESH_INTERVAL = Duration.ofSeconds(1);

    private final List<QueuedEmulatorTask> waiters = new ArrayList<>();
    private boolean refreshed;
    private long lastRefreshNs;

    public QueuedEmulatorTask join(Thread worker, AccountDescriptor profile, long turnOrder,
            SlotUrgency.Source source) {
        QueuedEmulatorTask ticket = new QueuedEmulatorTask(worker, profile, turnOrder, source);
        ticket.urgency = evaluate(ticket);
        if (ticket.urgency.urgent()) {
            log.info("{} queued as urgent for {}", ticket.profileName, ticket.urgency.label());
        }
        waiters.add(ticket);
        Collections.sort(waiters);
        return ticket;
    }

    /** Re-evaluates every waiter at most once per interval. Returns true when the order changed. */
    public boolean refresh(long nowNs) {
        if (waiters.isEmpty()) {
            return false;
        }
        if (refreshed && nowNs - lastRefreshNs < REFRESH_INTERVAL.toNanos()) {
            return false;
        }
        refreshed = true;
        lastRefreshNs = nowNs;
        boolean changed = false;
        for (QueuedEmulatorTask ticket : waiters) {
            SlotUrgency before = ticket.urgency;
            SlotUrgency now = evaluate(ticket);
            if (now == before) {
                continue;
            }
            ticket.urgency = now;
            changed = true;
            if (now.urgent()) {
                log.info("{} became urgent for {} while waiting for a slot", ticket.profileName, now.label());
            } else {
                log.info("{} is no longer urgent for {}; waiting in the normal order",
                        ticket.profileName, before.label());
            }
        }
        if (changed) {
            Collections.sort(waiters);
        }
        return changed;
    }

    /**
     * Removes the waiter that receives a slot. A reserved handoff is not charged to the
     * profile's urgent allowance, since it would have received the slot anyway.
     */
    public void served(QueuedEmulatorTask ticket, boolean handoff) {
        waiters.remove(ticket);
        if (!ticket.urgency.urgent() || handoff) {
            return;
        }
        log.info("{} takes the slot ahead of the normal order for {} ({} still waiting)",
                ticket.profileName, ticket.urgency.label(), waiters.size());
        try {
            ticket.urgencySource.granted(ticket.urgency);
        } catch (RuntimeException ex) {
            log.warn("Could not record the urgent slot of {}: {}", ticket.profileName, ex.toString());
        }
    }

    public boolean remove(QueuedEmulatorTask ticket) {
        return waiters.remove(ticket);
    }

    public QueuedEmulatorTask peek() {
        return waiters.isEmpty() ? null : waiters.get(0);
    }

    public List<QueuedEmulatorTask> waiters() {
        return Collections.unmodifiableList(waiters);
    }

    public int size() {
        return waiters.size();
    }

    /** One-based position, or 0 when the ticket is not waiting. */
    public int rankOf(QueuedEmulatorTask ticket) {
        return waiters.indexOf(ticket) + 1;
    }

    public void clear() {
        waiters.clear();
        refreshed = false;
    }

    private static SlotUrgency evaluate(QueuedEmulatorTask ticket) {
        try {
            SlotUrgency urgency = ticket.urgencySource.current();
            return urgency == null ? SlotUrgency.NONE : urgency;
        } catch (RuntimeException ex) {
            log.warn("Could not evaluate slot urgency of {}; using the normal order: {}",
                    ticket.profileName, ex.toString());
            return SlotUrgency.NONE;
        }
    }
}
