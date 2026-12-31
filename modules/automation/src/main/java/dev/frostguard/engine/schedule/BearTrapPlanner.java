package dev.frostguard.engine.schedule;

import java.time.Duration;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import dev.frostguard.api.configs.BearTrapChoiceEnum;

/**
 * Chooses which Bear Trap each account plays next. The first rally an account calls or joins locks
 * it to that trap for 48 hours (operator, 2026-12-30). The cooldown counts from the trap's start,
 * so that the same trap is open again two days later.
 */
final class BearTrapPlanner {

    static final Duration CYCLE = Duration.ofHours(48);
    static final Duration LENGTH = Duration.ofMinutes(30);
    /** An account is not sent to a trap this late unless it was already planned for it. */
    static final Duration LATEST_NEW_ARRIVAL = Duration.ofMinutes(20);
    /** From here on a planned account keeps its trap, so that preparation is not wasted. */
    static final Duration COMMITTED_BEFORE = Duration.ofMinutes(60);

    private static final int USABLE_SECONDS = 27 * 60;
    private static final int SECONDS_PER_VISIT = 180;
    private static final int SECONDS_PER_SERIAL_START = 90;
    private static final int SECONDS_PER_PARALLEL_START = 40;
    private static final int SECONDS_PER_SWITCH_VISIT = 120;

    record Occurrence(int trap, Instant start) {
        Instant end() {
            return start.plus(LENGTH);
        }

        boolean over(Instant now) {
            return !now.isBefore(end());
        }

        String format() {
            return trap + "@" + start;
        }

        static Occurrence parse(String value) {
            int at = value.indexOf('@');
            if (at < 0) {
                return null;
            }
            try {
                int trap = Integer.parseInt(value.substring(0, at));
                return trap == 1 || trap == 2 ? new Occurrence(trap, Instant.parse(value.substring(at + 1))) : null;
            } catch (NumberFormatException | DateTimeParseException malformed) {
                return null;
            }
        }
    }

    /**
     * @param lock the last trap in which the account sent a march
     * @param planned the trap it was last planned for
     * @param missed the last planned trap that ended without a march
     */
    record State(Occurrence lock, Occurrence planned, Occurrence missed) {
        static final State EMPTY = new State(null, null, null);

        static State parse(String value) {
            Map<String, Occurrence> parts = new HashMap<>();
            for (String part : (value == null ? "" : value).split(";")) {
                int equals = part.indexOf('=');
                if (equals > 0) {
                    Occurrence occurrence = Occurrence.parse(part.substring(equals + 1));
                    if (occurrence != null) {
                        parts.put(part.substring(0, equals), occurrence);
                    }
                }
            }
            return new State(parts.get("lock"), parts.get("planned"), parts.get("missed"));
        }

        String format() {
            List<String> parts = new ArrayList<>();
            add(parts, "lock", lock);
            add(parts, "planned", planned);
            add(parts, "missed", missed);
            return String.join(";", parts);
        }

        private static void add(List<String> parts, String name, Occurrence occurrence) {
            if (occurrence != null) {
                parts.add(name + "=" + occurrence.format());
            }
        }

        /** The state once a planned trap that is over has been counted as played or missed. */
        State settled(Instant now) {
            if (planned == null || !planned.over(now)) {
                return this;
            }
            return new State(lock, null, played(planned) ? null : planned);
        }

        boolean played(Occurrence occurrence) {
            return lock != null && !lock.start().isBefore(occurrence.start());
        }

        boolean allows(Occurrence occurrence) {
            return lock == null || lock.equals(occurrence)
                    || !occurrence.start().isBefore(lock.start().plus(CYCLE));
        }

        State lockedTo(Occurrence occurrence) {
            return new State(occurrence, planned, null);
        }
    }

    /** @param anchors one start of each configured trap */
    record Account(long id, String emulator, BearTrapChoiceEnum choice, int preferred,
            Map<Integer, Instant> anchors, State state) {

        boolean flexible() {
            return choice.flexible() && anchors.size() == 2;
        }

        int other() {
            return preferred == 1 ? 2 : 1;
        }
    }

    enum Reason { SELECTED, LOCKED, PLANNED, PREFERRED, AFTER_MISS, OVERFLOW, SOONEST, NO_ROOM }

    record Choice(Occurrence occurrence, Reason reason) {
    }

    private final Instant now;
    private final int capacity;
    private final Map<Instant, Integer> taken = new HashMap<>();
    private final Map<String, Integer> takenOnEmulator = new HashMap<>();
    private final Map<Long, Choice> choices = new LinkedHashMap<>();

    private BearTrapPlanner(Instant now, int capacity) {
        this.now = now;
        this.capacity = capacity;
    }

    /** Accounts that get at least one visit in a trap, estimated from the step times of 2026-12-30. */
    static int capacity(int slots, boolean oneStartAtATime) {
        int parallel = Math.max(1, slots);
        int spacing = oneStartAtATime ? SECONDS_PER_SERIAL_START : SECONDS_PER_PARALLEL_START;
        return Math.min(parallel * (USABLE_SECONDS / SECONDS_PER_VISIT), parallel + USABLE_SECONDS / spacing);
    }

    /** @param accounts in priority order */
    static Map<Long, Choice> plan(List<Account> accounts, int capacity, Instant now) {
        BearTrapPlanner planner = new BearTrapPlanner(now, capacity);
        planner.run(accounts);
        return planner.choices;
    }

    private void run(List<Account> accounts) {
        List<Account> open = new ArrayList<>();
        for (Account account : accounts) {
            if (!account.flexible()) {
                if (account.anchors().containsKey(account.preferred())) {
                    take(account, next(account.anchors().get(account.preferred()), account.preferred(), now),
                            Reason.SELECTED);
                }
                continue;
            }
            Optional<Choice> held = held(account);
            if (held.isPresent()) {
                take(account, held.get().occurrence(), held.get().reason());
            } else {
                open.add(account);
            }
        }
        // Accounts that prefer a trap get its places before those that fall back to it.
        List<Account> rest = new ArrayList<>();
        for (Account account : open) {
            if (account.choice() == BearTrapChoiceEnum.FALLBACK && !recovering(account)) {
                Occurrence preferred = firstAllowed(account, account.preferred());
                if (hasRoom(account, preferred)) {
                    take(account, preferred, Reason.PREFERRED);
                    continue;
                }
            }
            rest.add(account);
        }
        for (Account account : rest) {
            Choice choice = account.choice() == BearTrapChoiceEnum.AUTO ? soonest(account) : fallback(account);
            take(account, choice.occurrence(), choice.reason());
        }
    }

    private Optional<Choice> held(Account account) {
        State state = account.state().settled(now);
        if (state.lock() != null && !state.lock().over(now)) {
            return Optional.of(new Choice(state.lock(), Reason.LOCKED));
        }
        Occurrence planned = state.planned();
        if (planned != null && !now.isBefore(planned.start().minus(COMMITTED_BEFORE))
                && state.allows(planned) && onSchedule(account, planned)) {
            return Optional.of(new Choice(planned, Reason.PLANNED));
        }
        return Optional.empty();
    }

    private static boolean onSchedule(Account account, Occurrence occurrence) {
        long offset = Duration.between(account.anchors().get(occurrence.trap()), occurrence.start()).getSeconds();
        return offset >= 0 && offset % CYCLE.getSeconds() == 0;
    }

    /** True after a missed trap, until the preferred trap has come round again. */
    private boolean recovering(Account account) {
        Occurrence missed = account.state().settled(now).missed();
        if (missed == null || account.state().played(missed)) {
            return false;
        }
        Occurrence preferred = firstAllowed(account, account.preferred());
        Occurrence before = new Occurrence(preferred.trap(), preferred.start().minus(CYCLE));
        return !missed.start().isBefore(before.start()) && missed.start().isBefore(preferred.start());
    }

    private Choice fallback(Account account) {
        Occurrence preferred = firstAllowed(account, account.preferred());
        Occurrence other = firstAllowed(account, account.other());
        if (recovering(account)) {
            if (other.start().isBefore(preferred.start()) && hasRoom(account, other)) {
                return new Choice(other, Reason.AFTER_MISS);
            }
            if (hasRoom(account, preferred)) {
                return new Choice(preferred, Reason.PREFERRED);
            }
        }
        if (hasRoom(account, other)) {
            return new Choice(other, Reason.OVERFLOW);
        }
        return new Choice(preferred, Reason.NO_ROOM);
    }

    private Choice soonest(Account account) {
        List<Occurrence> options = new ArrayList<>(List.of(
                firstAllowed(account, account.preferred()), firstAllowed(account, account.other())));
        options.sort(Comparator.comparing(Occurrence::start));
        return options.stream().filter(option -> hasRoom(account, option)).findFirst()
                .map(option -> new Choice(option, Reason.SOONEST))
                .orElse(new Choice(options.get(0), Reason.NO_ROOM));
    }

    private Occurrence firstAllowed(Account account, int trap) {
        State state = account.state();
        Occurrence occurrence = next(account.anchors().get(trap), trap, now);
        if (now.isAfter(occurrence.start().plus(LATEST_NEW_ARRIVAL)) && !occurrence.equals(state.planned())) {
            occurrence = following(occurrence);
        }
        while (!state.allows(occurrence)) {
            occurrence = following(occurrence);
        }
        return occurrence;
    }

    private static Occurrence following(Occurrence occurrence) {
        return new Occurrence(occurrence.trap(), occurrence.start().plus(CYCLE));
    }

    /** The occurrence running at {@code now} or the next one. Like the schedule, none lies before the anchor. */
    static Occurrence next(Instant anchor, int trap, Instant now) {
        long cycles = Math.max(0,
                Math.floorDiv(Duration.between(anchor, now).minus(LENGTH).getSeconds(), CYCLE.getSeconds()));
        Occurrence occurrence = new Occurrence(trap, anchor.plus(CYCLE.multipliedBy(cycles)));
        while (occurrence.over(now)) {
            occurrence = following(occurrence);
        }
        return occurrence;
    }

    private boolean hasRoom(Account account, Occurrence occurrence) {
        return taken.getOrDefault(occurrence.start(), 0) < capacity
                && takenOnEmulator.getOrDefault(emulatorKey(account, occurrence), 0)
                        < USABLE_SECONDS / SECONDS_PER_SWITCH_VISIT;
    }

    private void take(Account account, Occurrence occurrence, Reason reason) {
        taken.merge(occurrence.start(), 1, Integer::sum);
        takenOnEmulator.merge(emulatorKey(account, occurrence), 1, Integer::sum);
        choices.put(account.id(), new Choice(occurrence, reason));
    }

    private static String emulatorKey(Account account, Occurrence occurrence) {
        return account.emulator() + "@" + occurrence.start();
    }
}
