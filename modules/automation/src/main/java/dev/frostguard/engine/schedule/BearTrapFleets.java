package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Finds the Bear Traps that more emulators want to play than may run at once. Accounts belong
 * to the same trap when their start time is equal. Every other trap keeps one order per emulator.
 */
final class BearTrapFleets {

    private static final Logger log = LoggerFactory.getLogger(BearTrapFleets.class);
    /** Preemption checks ask several times a second; the roster itself is cached for a second. */
    static final Duration REFRESH = Duration.ofMillis(500);
    /** Long enough for every account to collect its cleanup after the trap. */
    private static final Duration KEEP_AFTER_END = Duration.ofHours(6);

    private record Entry(AccountDescriptor account, Instant activation) {
    }

    private final Supplier<List<AccountDescriptor>> roster;
    private final Predicate<AccountDescriptor> canPlay;
    private final Predicate<AccountDescriptor> holdsSlot;
    private final IntSupplier slots;
    private final BooleanSupplier oneStartAtATime;
    private final Duration refresh;

    private final Map<Instant, BearTrapFleetOrder> orders = new HashMap<>();
    private final Set<Long> reported = new HashSet<>();
    private List<Entry> entries = List.of();
    private Instant entriesAt;
    private int knownCapacity = 1;
    private boolean knownOneStartAtATime = true;
    private Instant updatedAt;

    BearTrapFleets(Supplier<List<AccountDescriptor>> roster, Predicate<AccountDescriptor> canPlay,
            Predicate<AccountDescriptor> holdsSlot, IntSupplier slots, BooleanSupplier oneStartAtATime,
            Duration refresh) {
        this.oneStartAtATime = oneStartAtATime;
        this.roster = roster;
        this.canPlay = canPlay;
        this.holdsSlot = holdsSlot;
        this.slots = slots;
        this.refresh = refresh;
    }


    /** Minutes before activation needed to prepare everyone, or 0 when all emulators fit at once. */
    synchronized int leadMinutes(Instant activation, Clock clock) {
        List<Entry> group = entries(clock).stream().filter(entry -> entry.activation().equals(activation)).toList();
        int capacity = capacity();
        return emulators(group) > capacity || orders.containsKey(activation) ? lead(group, capacity) : 0;
    }

    /** One start for the whole group, so that every account of it is counted from the beginning. */
    private int lead(List<Entry> group, int capacity) {
        int lead = BearTrapFleetOrder.preparationLeadMinutes(
                group.size(), emulators(group), capacity, knownOneStartAtATime);
        for (Entry entry : group) {
            lead = Math.max(lead, BearTrapParticipationSchedule.preparationMinutes(entry.account())
                    + BearTrapParticipationSchedule.priorityLeadMinutes(entry.account()));
        }
        return lead;
    }

    /** The running shared order that includes this account. */
    synchronized Optional<BearTrapFleetOrder> of(long account, Clock clock) {
        return running(clock).stream().filter(order -> order.includes(account)).findFirst();
    }

    synchronized Optional<BearTrapFleetOrder> on(String emulator, Clock clock) {
        return running(clock).stream().filter(order -> order.includesEmulator(emulator)).findFirst();
    }

    /** The latest shared order this account took part in, also after its end. */
    synchronized Optional<BearTrapFleetOrder> latest(long account) {
        return orders.entrySet().stream()
                .filter(entry -> entry.getValue().knows(account))
                .max(Map.Entry.comparingByKey())
                .map(Map.Entry::getValue);
    }

    synchronized boolean claimYield(Clock clock) {
        return running(clock).stream().anyMatch(order -> order.claimYield(clock.instant()));
    }

    synchronized void changed() {
        updatedAt = null;
    }

    private List<BearTrapFleetOrder> running(Clock clock) {
        Instant now = clock.instant();
        if (stale(updatedAt, now)) {
            update(clock, now);
            updatedAt = now;
        }
        return orders.values().stream().filter(order -> now.isBefore(order.end())).toList();
    }

    private void update(Clock clock, Instant now) {
        orders.values().removeIf(order -> now.isAfter(order.end().plus(KEEP_AFTER_END)));
        Map<Instant, List<Entry>> groups = new HashMap<>();
        for (Entry entry : entries(clock)) {
            groups.computeIfAbsent(entry.activation(), ignored -> new ArrayList<>()).add(entry);
        }
        int capacity = capacity();
        Set<Instant> seen = new HashSet<>();
        groups.forEach((activation, group) -> {
            BearTrapFleetOrder order = orders.get(activation);
            int emulators = emulators(group);
            if (order == null && emulators <= capacity) {
                return;
            }
            int lead = lead(group, capacity);
            if (order == null && now.isBefore(activation.minus(Duration.ofMinutes(lead)))) {
                return;
            }
            List<Entry> ready = group.stream().filter(entry -> canPlay.test(entry.account())).toList();
            if (order == null) {
                // Once shared, the trap stays shared when accounts drop out, so that their state is kept.
                if (emulators(ready) <= capacity) {
                    return;
                }
                order = new BearTrapFleetOrder(activation, BearTrapParticipationSchedule.endOf(activation));
                orders.put(activation, order);
                log.info("Bear Trap at {}: {} account(s) on {} emulators share {} emulator slot(s); "
                        + "preparation starts {} min before", activation, ready.size(), emulators(ready),
                        capacity, lead);
            }
            seen.add(activation);
            order.update(ready.stream().map(entry -> member(entry.account())).toList(), capacity, now);
            report(order, ready);
        });
        orders.forEach((activation, order) -> {
            if (!seen.contains(activation) && now.isBefore(order.end())) {
                order.update(List.of(), capacity, now);
            }
        });
    }

    private void report(BearTrapFleetOrder order, List<Entry> ready) {
        for (Entry entry : ready) {
            AccountDescriptor account = entry.account();
            if (!order.holds(account.getId())) {
                reported.remove(account.getId());
            } else if (reported.add(account.getId())) {
                log.info("{} - Bear Trap turn on emulator {} across {} account(s); visits so far={}",
                        account.getName(), account.getEmulatorNumber(), ready.size(), order.visits(account.getId()));
            }
        }
    }

    private BearTrapFleetOrder.Member member(AccountDescriptor account) {
        return new BearTrapFleetOrder.Member(account.getId(), account.getEmulatorNumber(),
                Boolean.TRUE.equals(account.getConfig(ConfigurationKeyEnum.BEAR_TRAP_CALL_RALLY_BOOL, Boolean.class)),
                holdsSlot.test(account));
    }

    private List<Entry> entries(Clock clock) {
        Instant now = clock.instant();
        if (stale(entriesAt, now)) {
            List<Entry> found = new ArrayList<>();
            for (AccountDescriptor account : roster.get()) {
                if (account == null || account.getId() == null || !Boolean.TRUE.equals(account.getEnabled())
                        || account.getEmulatorNumber() == null || account.getEmulatorNumber().isBlank()
                        || !BearTrapTurns.enabled(account)) {
                    continue;
                }
                BearTrapParticipationSchedule.activation(account, clock)
                        .filter(activation -> !BearTrapOutsideHours.extraEmulatorAt(account, activation))
                        .ifPresent(activation -> found.add(new Entry(account, activation)));
            }
            found.sort(Comparator.comparingLong((Entry entry) -> priority(entry.account())).reversed()
                    .thenComparingLong(entry -> entry.account().getId()));
            entries = found;
            entriesAt = now;
            if (found.size() > 1) {
                knownCapacity = Math.max(1, slots.getAsInt());
                knownOneStartAtATime = oneStartAtATime.getAsBoolean();
            }
        }
        return entries;
    }

    private boolean stale(Instant at, Instant now) {
        return at == null || refresh.isZero() || now.isBefore(at) || !now.isBefore(at.plus(refresh));
    }

    private int capacity() {
        return knownCapacity;
    }

    private static int emulators(List<Entry> group) {
        return (int) group.stream().map(entry -> entry.account().getEmulatorNumber()).distinct().count();
    }

    private static long priority(AccountDescriptor account) {
        return account.getPriority() == null ? 0L : account.getPriority();
    }
}
