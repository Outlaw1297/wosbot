package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.engine.schedule.BearTrapFleetOrder.Member;

class BearTrapFleetOrderTest {

    private static final Instant ACTIVATION = Instant.parse("2027-01-01T19:00:00Z");
    private static final Instant END = ACTIVATION.plus(Duration.ofMinutes(30));

    private final BearTrapFleetOrder order = new BearTrapFleetOrder(ACTIVATION, END);
    private final Set<Long> withSlot = new HashSet<>();
    private Instant now = ACTIVATION.minus(Duration.ofMinutes(20));

    @Test
    void preparesEveryAccountInWavesAndKeepsTheLastWaveForTheStart() {
        Set<Long> prepared = new HashSet<>();
        update(5, 2);
        for (int wave = 0; wave < 3; wave++) {
            List<Long> seated = seated(5).stream().filter(id -> !order.isPrepared(id)).toList();
            assertEquals(wave < 2 ? 2 : 1, seated.size());
            for (long id : seated) {
                assertTrue(prepared.add(id), "nobody prepares twice");
                arrive(id, 5, 2);
                order.prepared(id, now);
            }
            for (long id : seated) {
                if (order.successorNeedsPreparation(id, now)) {
                    leave(id, 5, 2);
                }
            }
        }
        assertEquals(5, prepared.size());
        assertEquals(List.of(4L, 5L), seated(5), "the last prepared accounts wait for the start");
    }

    @Test
    void preparedAccountsReturnOnlyShortlyBeforeTheStart() {
        update(3, 2);
        for (long id = 1; id <= 3; id++) {
            order.prepared(id, now);
        }
        order.update(List.of(member(1)), 2, now);
        update(3, 2);
        assertEquals(List.of(1L), seated(3));

        now = ACTIVATION.minus(BearTrapFleetOrder.returnLead(2));
        update(3, 2);
        assertEquals(List.of(1L, 2L), seated(3));
    }

    @Test
    void everyAccountPlaysOnceBeforeAnyPlaysTwice() {
        now = ACTIVATION;
        update(5, 2);
        List<Long> played = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            int round = i / 5;
            long id = seated(5).stream().filter(seat -> order.visits(seat) == round).findFirst().orElseThrow();
            arrive(id, 5, 2);
            order.prepared(id, now);
            played.add(id);
            now = now.plusSeconds(30);
            leave(id, 5, 2);
        }
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), Set.copyOf(played.subList(0, 5)));
        assertEquals(Set.of(1L, 2L, 3L, 4L, 5L), Set.copyOf(played.subList(5, 10)));
    }

    @Test
    void prefersTheAccountWhoseRallyIsHomeOnArrival() {
        now = ACTIVATION;
        update(3, 1);
        for (long id = 1; id <= 3; id++) {
            assertTrue(order.holds(id));
            arrive(id, 3, 1);
            order.prepared(id, now);
            order.rallyOut(id, now.plusSeconds(id == 1 ? 600 : 60));
            now = now.plusSeconds(10);
            leave(id, 3, 1);
        }
        assertTrue(order.holds(2), "account 1 played longest ago but cannot call yet");
    }

    @Test
    void neverSeatsTwoAccountsOfOneEmulator() {
        now = ACTIVATION;
        List<Member> members = List.of(new Member(1, "a", true, true), new Member(2, "a", true, false),
                new Member(3, "b", true, true), new Member(4, "c", true, false));
        order.update(members, 2, now);
        assertTrue(order.holds(1));
        assertTrue(order.holds(3));

        order.begin(1, now);
        order.finish(1, false, now);
        assertEquals(2L, order.holder("a").orElseThrow(), "a character switch is cheaper than a cold start");
    }

    @Test
    void anAccountThatFailsToSignInTwiceSitsOut() {
        now = ACTIVATION;
        update(2, 1);
        for (int attempt = 0; attempt < BearTrapFleetOrder.MAX_FAILURES; attempt++) {
            assertTrue(order.holds(1));
            withSlot.add(1L);
            update(2, 1);
            withSlot.remove(1L);
            update(2, 1);
            assertTrue(order.holds(2));
            arrive(2, 2, 1);
            order.prepared(2, now);
            order.finish(2, false, now);
            withSlot.remove(2L);
            if (order.holds(2)) {
                withSlot.add(2L);
            }
            update(2, 1);
        }
        assertTrue(order.holds(2));
        assertTrue(order.successor(2, now).isEmpty());
    }

    @Test
    void waitingForASlotHasNoLimitButAHangingStartHas() {
        now = ACTIVATION;
        update(2, 1);
        now = now.plus(BearTrapFleetOrder.signInLimit(1)).plusSeconds(60);
        update(2, 1);
        assertTrue(order.holds(1));

        withSlot.add(1L);
        update(2, 1);
        now = now.plus(BearTrapFleetOrder.signInLimit(1)).plusSeconds(1);
        update(2, 1);
        assertTrue(order.wasPassedOver(1));
        assertTrue(order.holds(2));
    }

    @Test
    void aPausedAccountGivesUpItsSeat() {
        now = ACTIVATION;
        update(2, 1);
        order.update(List.of(member(2)), 1, now);
        assertFalse(order.holds(1));
        assertTrue(order.holds(2));
    }

    @Test
    void nobodyNewStartsAtTheEnd() {
        now = END.minus(BearTrapFleetOrder.LAST_START_BEFORE_END).minusSeconds(10);
        update(2, 1);
        arrive(1, 2, 1);
        order.prepared(1, now);
        assertTrue(order.successor(1, now).isPresent());
        now = now.plusSeconds(20);
        assertTrue(order.successor(1, now).isEmpty());
    }

    @Test
    void preparationStartsEarlierForMoreAccountsAndFewerSlots() {
        assertEquals(47, BearTrapFleetOrder.preparationLeadMinutes(14, 14, 1, true));
        assertEquals(28, BearTrapFleetOrder.preparationLeadMinutes(14, 14, 4, true));
        assertEquals(28, BearTrapFleetOrder.preparationLeadMinutes(14, 14, 5, true),
                "starts one at a time do not get faster with a fifth slot");
        assertEquals(17, BearTrapFleetOrder.preparationLeadMinutes(14, 14, 4, false));
        assertTrue(BearTrapFleetOrder.preparationLeadMinutes(8, 8, 4, true) < 28);
        assertEquals(60, BearTrapFleetOrder.preparationLeadMinutes(100, 100, 1, true));
    }

    @Test
    void moreSlotsLeaveMoreTimeForQueuedStarts() {
        assertEquals(Duration.ofMinutes(3), BearTrapFleetOrder.signInLimit(1));
        assertTrue(BearTrapFleetOrder.signInLimit(8).compareTo(Duration.ofSeconds(8 * 114)) > 0,
                "eight of the slowest measured starts fit");
        assertTrue(BearTrapFleetOrder.returnLead(5).compareTo(BearTrapFleetOrder.returnLead(2)) > 0);
    }

    private void update(int accounts, int slots) {
        List<Member> members = new ArrayList<>();
        for (long id = 1; id <= accounts; id++) {
            members.add(member(id));
        }
        order.update(members, slots, now);
    }

    private Member member(long id) {
        return new Member(id, "e" + id, true, withSlot.contains(id));
    }

    private void arrive(long id, int accounts, int slots) {
        withSlot.add(id);
        update(accounts, slots);
        order.begin(id, now);
    }

    private void leave(long id, int accounts, int slots) {
        order.finish(id, false, now);
        if (!order.holds(id)) {
            withSlot.remove(id);
        }
        update(accounts, slots);
    }

    private List<Long> seated(int accounts) {
        List<Long> seated = new ArrayList<>();
        for (long id = 1; id <= accounts; id++) {
            if (order.holds(id)) {
                seated.add(id);
            }
        }
        return seated;
    }
}
