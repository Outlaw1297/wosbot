package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Shares the emulator slots among more emulators than may run at once during one Bear Trap.
 * Only an account holding a seat may use an emulator; the others wait without one.
 */
final class BearTrapFleetOrder {

    /** From a free slot until the account can act, when emulators start one after another. */
    static final Duration COLD_START = Duration.ofSeconds(120);
    /** Cold starts are serialized at about 80 seconds each (114 at most), so a whole wave queues up. */
    private static final Duration SIGN_IN_BASE = Duration.ofMinutes(3);
    private static final Duration SIGN_IN_PER_QUEUED_START = Duration.ofMinutes(2);
    private static final Duration RETURN_LEAD = Duration.ofMinutes(3);
    private static final Duration RETURN_PER_QUEUED_START = Duration.ofSeconds(80);
    /** A cold start this late leaves nothing to do. */
    static final Duration LAST_START_BEFORE_END = Duration.ofSeconds(150);
    static final int MAX_FAILURES = 2;
    /** Time for a waiting account to take a slot that another profile freed for it. */
    private static final Duration YIELD_GRACE = Duration.ofSeconds(30);

    private static final int SECONDS_PER_WAVE = 180;
    private static final int SECONDS_PER_COLD_START = 90;
    private static final int SECONDS_PER_PARALLEL_START = 40;
    private static final int SECONDS_FOR_LAST_PREPARATION = 90;
    private static final int SECONDS_TO_FREE_SLOTS = 300;
    /** Accounts not prepared by then prepare on their first visit. */
    private static final int MAX_LEAD_MINUTES = 60;

    /** @param holdsSlot whether the account's queue has an emulator slot right now */
    record Member(long id, String emulator, boolean calls, boolean holdsSlot) {
    }

    private static final class State {
        boolean prepared;
        boolean participated;
        boolean passedOver;
        boolean troopsReturning;
        boolean petsPending;
        int visits;
        int failures;
        Instant lastTurn = Instant.MIN;
        Instant rallyBackAt;
    }

    private static final class Seat {
        final String emulator;
        Instant since;
        boolean hasSlot;
        boolean started;

        Seat(String emulator, Instant since, boolean hasSlot) {
            this.emulator = emulator;
            this.since = since;
            this.hasSlot = hasSlot;
        }
    }

    private final Instant activation;
    private final Instant end;
    private final Map<Long, State> states = new HashMap<>();
    private final Map<Long, Seat> seats = new LinkedHashMap<>();
    private List<Member> members = List.of();
    private int yielding;
    private Instant yieldingSince = Instant.MIN;
    private int capacity = 1;

    BearTrapFleetOrder(Instant activation, Instant end) {
        this.activation = activation;
        this.end = end;
    }

    /**
     * Minutes before activation at which preparation has to begin. On 2026-12-30 a cold start took
     * 80 seconds and starts ran one at a time; recalling and pets took about 50 seconds more.
     */
    static int preparationLeadMinutes(int accounts, int emulators, int slots, boolean oneStartAtATime) {
        int parallel = Math.max(1, slots);
        int waves = (accounts + parallel - 1) / parallel;
        int perStart = oneStartAtATime ? SECONDS_PER_COLD_START : SECONDS_PER_PARALLEL_START;
        int seconds = Math.max(waves * SECONDS_PER_WAVE,
                emulators * perStart + SECONDS_FOR_LAST_PREPARATION) + SECONDS_TO_FREE_SLOTS;
        return Math.min(MAX_LEAD_MINUTES, (seconds + 59) / 60);
    }

    /** Long enough for the last start of a full wave. */
    static Duration signInLimit(int slots) {
        return SIGN_IN_BASE.plus(SIGN_IN_PER_QUEUED_START.multipliedBy(Math.max(1, slots) - 1));
    }

    /** A prepared account that gave up its emulator starts again this early, so that it is ready at activation. */
    static Duration returnLead(int slots) {
        return RETURN_LEAD.plus(RETURN_PER_QUEUED_START.multipliedBy(Math.max(1, slots) - 1));
    }

    Instant end() {
        return end;
    }

    /** @param ready accounts that can play right now, in priority order */
    synchronized void update(List<Member> ready, int slots, Instant now) {
        members = List.copyOf(ready);
        capacity = Math.max(1, slots);
        Map<Long, Member> byId = new HashMap<>();
        for (Member member : members) {
            byId.put(member.id(), member);
            state(member.id());
        }
        for (Long id : new ArrayList<>(seats.keySet())) {
            Seat seat = seats.get(id);
            Member member = byId.get(id);
            if (member == null) {
                seats.remove(id);
            } else {
                follow(id, seat, member, now);
            }
        }
        fill(now);
    }

    private void follow(long id, Seat seat, Member member, Instant now) {
        State state = state(id);
        if (member.holdsSlot() && !seat.hasSlot) {
            seat.hasSlot = true;
            seat.since = now;
        } else if (!member.holdsSlot() && seat.hasSlot) {
            // The queue gave the slot up on its own, usually after a failed start.
            drop(id, now);
            return;
        }
        // Waiting for a slot has no limit: the account stays queued for it, and moving the seat
        // on would only make it give up the slot it finally gets.
        if (seat.hasSlot && now.isAfter(deadline(seat, state))) {
            state.passedOver = true;
            drop(id, now);
        }
    }

    private Instant deadline(Seat seat, State state) {
        if (!seat.started) {
            return seat.since.plus(signInLimit(capacity));
        }
        return state.prepared
                ? later(seat.since, activation).plus(BearTrapTurnOrder.TURN_LIMIT)
                : seat.since.plus(BearTrapTurnOrder.PREPARATION_LIMIT);
    }

    private void drop(long id, Instant now) {
        seats.remove(id);
        State state = state(id);
        state.lastTurn = now;
        state.failures++;
    }

    synchronized Optional<Long> holder(String emulator) {
        return seats.entrySet().stream()
                .filter(entry -> entry.getValue().emulator.equals(emulator))
                .map(Map.Entry::getKey)
                .findFirst();
    }

    /**
     * Claims the right to free one slot for an account that has a turn but no slot. Each waiting
     * account asks for one slot only, so that not every running profile closes for the same one.
     */
    synchronized boolean claimYield(Instant now) {
        if (now.isAfter(yieldingSince.plus(YIELD_GRACE))) {
            yielding = 0;
        }
        long waiting = seats.values().stream().filter(seat -> !seat.hasSlot).count();
        if (waiting == 0) {
            yielding = 0;
        }
        if (waiting <= yielding) {
            return false;
        }
        yielding++;
        yieldingSince = now;
        return true;
    }

    synchronized boolean holds(long id) {
        return seats.containsKey(id);
    }

    synchronized boolean includes(long id) {
        return members.stream().anyMatch(member -> member.id() == id);
    }

    synchronized boolean includesEmulator(String emulator) {
        return members.stream().anyMatch(member -> member.emulator().equals(emulator));
    }

    synchronized boolean knows(long id) {
        return states.containsKey(id);
    }

    synchronized void begin(long id, Instant now) {
        state(id).participated = true;
        Seat seat = seats.get(id);
        if (seat != null && !seat.started) {
            seat.hasSlot = true;
            seat.started = true;
            seat.since = now;
        }
    }

    synchronized void prepared(long id, Instant now) {
        state(id).prepared = true;
        Seat seat = seats.get(id);
        if (seat != null) {
            seat.since = now;
        }
    }

    synchronized boolean isPrepared(long id) {
        return state(id).prepared;
    }

    synchronized void troopsReturning(long id, boolean returning) {
        state(id).troopsReturning = returning;
    }

    synchronized boolean troopsReturning(long id) {
        return state(id).troopsReturning;
    }

    synchronized void petsPending(long id, boolean pending) {
        state(id).petsPending = pending;
    }

    synchronized boolean petsPending(long id) {
        return state(id).petsPending;
    }

    /** Ends the visit and gives the seat to the next account, or back to this one when nobody waits. */
    synchronized void finish(long id, boolean failed, Instant now) {
        Seat seat = seats.get(id);
        if (seat == null) {
            return;
        }
        State state = state(id);
        if (failed) {
            state.failures++;
        } else {
            state.failures = 0;
            if (!now.isBefore(activation)) {
                state.visits++;
            }
        }
        state.lastTurn = now;
        Optional<Member> next = candidates(id, now).stream().min(order(seat.emulator, now));
        if (next.isEmpty()) {
            seat.since = now;
            return;
        }
        seats.remove(id);
        grant(next.get(), now);
        fill(now);
    }

    /** The account that would take this one's seat. */
    synchronized Optional<Member> successor(long id, Instant now) {
        Seat seat = seats.get(id);
        return seat == null ? Optional.empty() : candidates(id, now).stream().min(order(seat.emulator, now));
    }

    synchronized boolean successorNeedsPreparation(long id, Instant now) {
        return seats.containsKey(id) && candidates(id, now).stream().anyMatch(member -> !state(member.id()).prepared);
    }

    synchronized int visits(long id) {
        return state(id).visits;
    }

    synchronized Optional<Duration> untilOtherCanCall(long id, Instant now) {
        return candidates(id, now).stream()
                .filter(Member::calls)
                .map(member -> untilRallyBack(member.id(), now))
                .min(Comparator.naturalOrder());
    }

    synchronized boolean wasPassedOver(long id) {
        return state(id).passedOver;
    }

    synchronized void rallyOut(long id, Instant backAt) {
        state(id).rallyBackAt = backAt;
    }

    synchronized Duration untilRallyBack(long id, Instant now) {
        Instant backAt = state(id).rallyBackAt;
        return backAt != null && now.isBefore(backAt) ? Duration.between(now, backAt) : Duration.ZERO;
    }

    synchronized boolean tookPart(long id) {
        return state(id).participated;
    }

    synchronized boolean leave(long id) {
        State state = states.get(id);
        if (state == null || !state.participated) {
            return false;
        }
        state.participated = false;
        return true;
    }

    private void fill(Instant now) {
        while (seats.size() < capacity) {
            Optional<Member> next = candidates(null, now).stream().min(order(null, now));
            if (next.isEmpty()) {
                return;
            }
            grant(next.get(), now);
        }
    }

    private void grant(Member member, Instant now) {
        seats.put(member.id(), new Seat(member.emulator(), now, member.holdsSlot()));
        state(member.id()).passedOver = false;
    }

    /** @param leaving the seated account whose seat would become free, or null */
    private List<Member> candidates(Long leaving, Instant now) {
        if (Duration.between(now, end).compareTo(LAST_START_BEFORE_END) < 0) {
            return List.of();
        }
        Set<String> busy = new HashSet<>();
        seats.forEach((id, seat) -> {
            if (!id.equals(leaving)) {
                busy.add(seat.emulator);
            }
        });
        boolean anyReliable = members.stream().anyMatch(member -> state(member.id()).failures < MAX_FAILURES);
        boolean mayReturn = !now.isBefore(activation.minus(returnLead(capacity)));
        return members.stream()
                .filter(member -> !seats.containsKey(member.id()))
                .filter(member -> !busy.contains(member.emulator()))
                .filter(member -> !anyReliable || state(member.id()).failures < MAX_FAILURES)
                .filter(member -> mayReturn || !state(member.id()).prepared)
                .toList();
    }

    private Comparator<Member> order(String freedEmulator, Instant now) {
        if (now.isBefore(activation)) {
            // An account that already runs needs no cold start.
            return Comparator.<Member>comparingInt(member -> state(member.id()).prepared ? 1 : 0)
                    .thenComparingInt(member -> state(member.id()).failures)
                    .thenComparing(member -> state(member.id()).lastTurn)
                    .thenComparingInt(member -> member.holdsSlot() ? 0 : 1)
                    .thenComparingInt(member -> member.emulator().equals(freedEmulator) ? 0 : 1);
        }
        Instant arrival = now.plus(COLD_START);
        return Comparator.<Member>comparingInt(member -> state(member.id()).visits)
                .thenComparingInt(member -> state(member.id()).failures)
                .thenComparingInt(member -> member.calls() && !untilRallyBack(member.id(), arrival).isZero() ? 1 : 0)
                .thenComparingInt(member -> member.emulator().equals(freedEmulator) ? 0 : 1)
                .thenComparing(member -> state(member.id()).lastTurn);
    }

    private State state(long id) {
        return states.computeIfAbsent(id, ignored -> new State());
    }

    private static Instant later(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }
}
