package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Whose turn it is in one Bear Trap on one emulator, and what each account left running in the game.
 * Rallies and marches continue after an account signs out, so their state has to outlive its turn.
 */
final class BearTrapTurnOrder {

    /** Of 202 direct switches measured in December 2026 the slowest took 90 seconds. */
    static final Duration SIGN_IN_LIMIT = Duration.ofSeconds(180);
    /** Upper bound for a turn that no longer reports back; a healthy turn ends itself earlier. */
    static final Duration TURN_LIMIT = Duration.ofSeconds(210);
    static final Duration PREPARATION_LIMIT = Duration.ofMinutes(6);
    static final int MAX_MISSED_SIGN_INS = 2;

    record Event(Instant preparationStart, Instant activation, Instant end) {
    }

    private Event event;
    private Long holder;
    private Instant since;
    private boolean started;
    private final Set<Long> prepared = new HashSet<>();
    private final Set<Long> participants = new HashSet<>();
    private final Set<Long> petsPending = new HashSet<>();
    private final Set<Long> troopsReturning = new HashSet<>();
    private final Set<Long> passedOver = new HashSet<>();
    private final Map<Long, Integer> missedSignIns = new HashMap<>();
    private final Map<Long, Instant> rallyBackAt = new HashMap<>();

    /**
     * The account that may use the emulator now. A turn past its deadline moves on here.
     *
     * @param ready accounts that can play right now, in turn order
     */
    synchronized Optional<Long> holder(List<Long> ready, Event current, Instant now) {
        if (event == null || !now.isBefore(event.end())) {
            startEvent(current);
        }
        List<Long> candidates = withoutBenched(ready);
        if (candidates.isEmpty()) {
            holder = null;
            return Optional.empty();
        }
        if (holder == null || !candidates.contains(holder)) {
            grant(next(ready, candidates), now);
        } else if (now.isAfter(deadline())) {
            passedOver.add(holder);
            if (!started) {
                missedSignIns.merge(holder, 1, Integer::sum);
            }
            grant(next(ready, withoutBenched(ready)), now);
        }
        return Optional.of(holder);
    }

    /** The account is signed in and acting. */
    synchronized void begin(long account, Instant now) {
        if (isHolder(account) && !started) {
            started = true;
            since = now;
        }
        participants.add(account);
    }

    synchronized void prepared(long account, Instant now) {
        prepared.add(account);
        if (isHolder(account)) {
            since = now;
        }
    }

    synchronized boolean isPrepared(long account) {
        return prepared.contains(account);
    }

    synchronized void petsPending(long account, boolean pending) {
        if (pending) {
            petsPending.add(account);
        } else {
            petsPending.remove(account);
        }
    }

    synchronized boolean petsPending(long account) {
        return petsPending.contains(account);
    }

    synchronized void troopsReturning(long account, boolean returning) {
        if (returning) {
            troopsReturning.add(account);
        } else {
            troopsReturning.remove(account);
        }
    }

    synchronized boolean troopsReturning(long account) {
        return troopsReturning.contains(account);
    }

    synchronized void finish(long account, List<Long> ready, Instant now) {
        if (isHolder(account) && !ready.isEmpty()) {
            grant(next(ready, withoutBenched(ready)), now);
        }
    }

    /** True after a deadline took the turn away, until the account gets another one. */
    synchronized boolean wasPassedOver(long account) {
        return passedOver.contains(account);
    }

    synchronized void rallyOut(long account, Instant backAt) {
        rallyBackAt.put(account, backAt);
    }

    synchronized boolean ownRallyOut(long account, Instant now) {
        return !untilRallyBack(account, now).isZero();
    }

    /** Zero when no rally is known to be out, so the account could call one now. */
    synchronized Duration untilRallyBack(long account, Instant now) {
        Instant backAt = rallyBackAt.get(account);
        return backAt != null && now.isBefore(backAt) ? Duration.between(now, backAt) : Duration.ZERO;
    }

    synchronized boolean tookPart(long account) {
        return participants.contains(account);
    }

    /** Reports once whether the account took part, so that its other tasks are resumed once. */
    synchronized boolean leave(long account) {
        return participants.remove(account);
    }

    private void startEvent(Event current) {
        event = current;
        holder = null;
        started = false;
        prepared.clear();
        petsPending.clear();
        troopsReturning.clear();
        passedOver.clear();
        missedSignIns.clear();
        rallyBackAt.clear();
    }

    private boolean isHolder(long account) {
        return holder != null && holder == account;
    }

    private void grant(Long account, Instant now) {
        boolean sameAccount = account.equals(holder);
        holder = account;
        started = sameAccount && started;
        since = now;
        passedOver.remove(account);
    }

    private Instant deadline() {
        if (!started) {
            return later(since, event.preparationStart()).plus(SIGN_IN_LIMIT);
        }
        return prepared.contains(holder)
                ? later(since, event.activation()).plus(TURN_LIMIT)
                : since.plus(PREPARATION_LIMIT);
    }

    /** An account that keeps failing to sign in is skipped, unless nobody else is left. */
    synchronized List<Long> withoutBenched(List<Long> ready) {
        List<Long> reliable = ready.stream()
                .filter(account -> missedSignIns.getOrDefault(account, 0) < MAX_MISSED_SIGN_INS)
                .toList();
        return reliable.isEmpty() ? ready : reliable;
    }

    private Long next(List<Long> ready, List<Long> candidates) {
        int from = holder == null ? -1 : ready.indexOf(holder);
        for (int step = 1; step <= ready.size(); step++) {
            Long account = ready.get(Math.floorMod(from + step, ready.size()));
            if (candidates.contains(account)) {
                return account;
            }
        }
        return candidates.get(0);
    }

    private static Instant later(Instant first, Instant second) {
        return first.isAfter(second) ? first : second;
    }
}
