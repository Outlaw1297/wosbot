package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

class EmulatorSlotQueueTest {

    private static final long STEP = EmulatorSlotQueue.REFRESH_INTERVAL.toNanos();

    private final EmulatorSlotQueue queue = new EmulatorSlotQueue();

    @Test
    void urgentProfilePassesProfilesThatWaitedLonger() {
        QueuedEmulatorTask ordinary = join(1, 100, 0, new Source(SlotUrgency.NONE));
        QueuedEmulatorTask urgent = join(2, 1, 50, new Source(SlotUrgency.BEAR_TRAP));

        assertSame(urgent, queue.peek());
        assertEquals(2, queue.rankOf(ordinary));
    }

    @Test
    void profileThatBecomesUrgentWhileWaitingMovesToTheFront() {
        QueuedEmulatorTask ordinary = join(1, 10, 1, new Source(SlotUrgency.NONE));
        Source trap = new Source(SlotUrgency.NONE);
        QueuedEmulatorTask waiting = join(2, 10, 2, trap);
        assertFalse(queue.refresh(0));
        assertSame(ordinary, queue.peek());

        trap.urgency = SlotUrgency.BEAR_TRAP;

        assertTrue(queue.refresh(STEP));
        assertSame(waiting, queue.peek());
    }

    @Test
    void profileReturnsToItsPlaceWhenTheUrgencyEnds() {
        QueuedEmulatorTask ordinary = join(1, 10, 1, new Source(SlotUrgency.NONE));
        Source trap = new Source(SlotUrgency.BEAR_TRAP);
        QueuedEmulatorTask waiting = join(2, 10, 2, trap);

        trap.urgency = SlotUrgency.NONE;
        queue.refresh(0);

        assertEquals(List.of(ordinary, waiting), queue.waiters());
    }

    @Test
    void urgentProfilesKeepTheNormalOrderAmongThemselves() {
        QueuedEmulatorTask later = join(1, 10, 9, new Source(SlotUrgency.BEAR_TRAP));
        QueuedEmulatorTask earlier = join(2, 10, 4, new Source(SlotUrgency.BEAR_TRAP));

        assertEquals(List.of(earlier, later), queue.waiters());
    }

    @Test
    void bearTrapGoesBeforeAShieldRenewal() {
        QueuedEmulatorTask ordinary = join(1, 10, 1, new Source(SlotUrgency.NONE));
        QueuedEmulatorTask shield = join(2, 10, 2, new Source(SlotUrgency.CITY_SHIELD));
        QueuedEmulatorTask trap = join(3, 10, 3, new Source(SlotUrgency.BEAR_TRAP));

        assertEquals(List.of(trap, shield, ordinary), queue.waiters());
    }

    @Test
    void urgencyIsEvaluatedOncePerInterval() {
        Source trap = new Source(SlotUrgency.NONE);
        join(1, 10, 1, trap);
        queue.refresh(0);
        int evaluations = trap.evaluations;

        queue.refresh(STEP / 2);
        assertEquals(evaluations, trap.evaluations);

        queue.refresh(STEP);
        assertEquals(evaluations + 1, trap.evaluations);
    }

    @Test
    void onlyASlotTakenFromTheQueueAsUrgentIsCharged() {
        Source urgent = new Source(SlotUrgency.CITY_SHIELD);
        Source handedOff = new Source(SlotUrgency.BEAR_TRAP);
        Source ordinary = new Source(SlotUrgency.NONE);

        queue.served(join(1, 10, 1, urgent), false);
        queue.served(join(2, 10, 2, handedOff), true);
        queue.served(join(3, 10, 3, ordinary), false);

        assertEquals(List.of(SlotUrgency.CITY_SHIELD), urgent.grants);
        assertTrue(handedOff.grants.isEmpty());
        assertTrue(ordinary.grants.isEmpty());
        assertEquals(0, queue.size());
    }

    @Test
    void failedEvaluationLeavesTheProfileInTheNormalOrder() {
        Source broken = new Source(SlotUrgency.BEAR_TRAP);
        broken.fail = true;
        QueuedEmulatorTask ordinary = join(1, 10, 1, new Source(SlotUrgency.NONE));
        QueuedEmulatorTask waiting = join(2, 10, 2, broken);

        assertEquals(List.of(ordinary, waiting), queue.waiters());
    }

    private QueuedEmulatorTask join(long id, long priority, long turn, Source source) {
        AccountDescriptor profile = new AccountDescriptor(id, "p" + id, String.valueOf(id), true, priority, 0L);
        return queue.join(Thread.currentThread(), profile, turn, source);
    }

    private static final class Source implements SlotUrgency.Source {
        private SlotUrgency urgency;
        private boolean fail;
        private int evaluations;
        private final List<SlotUrgency> grants = new ArrayList<>();

        private Source(SlotUrgency urgency) {
            this.urgency = urgency;
        }

        @Override
        public SlotUrgency current() {
            evaluations++;
            if (fail) {
                throw new IllegalStateException("simulated");
            }
            return urgency;
        }

        @Override
        public void granted(SlotUrgency granted) {
            grants.add(granted);
        }
    }
}
