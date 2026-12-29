package dev.frostguard.tasks.alliance;

import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/**
 * Sends one scout to each listed city. A scout goes out only when the open city card repeats the
 * coordinates and the alliance, and the scout window repeats the coordinates and asks for meat.
 * Attack, Rally, Teleport and paid march slots share these screens and are never tapped.
 */
final class AllianceScoutVisit {

    static final int SETTLE_CHECKS = 4;
    static final long CHECK_MS = 400;
    /** Scouts return within seconds, but the slots may be held by marches that take much longer. */
    static final int SLOT_CHECKS = 40;
    static final long SLOT_CHECK_MS = 3_000;
    /** A slot can fill between the check and the scout, but only so often. */
    static final int ATTEMPTS_PER_CITY = 3;
    /** A scout costs this much per furnace level: 21,000 at level 21, 40,000 at FC10, which counts as level 40. */
    static final int MEAT_PER_LEVEL = 1_000;
    static final int MAX_MEAT = 60_000;

    private AllianceScoutVisit() {
    }

    enum Outcome {
        SENT,
        SHIELDED,
        /** The position is empty or holds something else, so the city has moved. */
        NOT_THERE,
        OTHER_ALLIANCE,
        /** The card offers no active Scout, for example for a member of the character's own alliance. */
        NOT_OFFERED,
        BELOW_MINIMUM_FURNACE,
        /** The screens could not be read, so nothing was sent. */
        UNREADABLE
    }

    record Entry(ScoutTarget target, Outcome outcome) {
    }

    /** @param stopReason why the visit ended before the last city, or {@code null} */
    record Result(List<Entry> entries, String stopReason) {
        List<ScoutTarget> with(Outcome outcome) {
            return entries.stream().filter(entry -> entry.outcome() == outcome).map(Entry::target).toList();
        }
    }

    enum Card {
        CLOSED,
        /** A card for another position, or for an empty tile. */
        OTHER_POSITION,
        OTHER_ALLIANCE,
        SCOUT_INACTIVE,
        SCOUT_READY
    }

    enum Window {
        CLOSED,
        SHIELDED,
        /** The scout window repeats the coordinates of the target. */
        SCOUT
    }

    enum Confirmed {
        MAP,
        /** The game offers ways to get another march slot. */
        SLOTS_FULL,
        UNKNOWN
    }

    interface Host {
        boolean moveMapTo(ScoutTarget target);

        /** The red screen edge of an approaching attack or scout. */
        boolean isUnderThreat();

        void openCity();

        Card card(ScoutTarget target);

        void tapScout();

        Window window(ScoutTarget target);

        /** The price in meat, or a negative number when it is in another currency or cannot be read. */
        int meatPrice();

        void confirmScout();

        Confirmed confirmed();

        /** True unless every march slot is in use. */
        boolean hasFreeSlot();

        /** Closes any card or window with Back until the bare map shows. */
        boolean returnToMap();

        void sleep(long millis);

        /** Called as soon as a city is settled, so a later failure does not lose it. */
        void settled(Entry entry);
    }

    /** @param minimumLevel lowest furnace level worth a scout, where FC5 is 35 */
    static Result run(Host host, List<ScoutTarget> targets, int minimumLevel) {
        List<Entry> entries = new ArrayList<>();
        for (ScoutTarget target : targets) {
            Outcome outcome = null;
            for (int attempt = 1; outcome == null; attempt++) {
                if (attempt > ATTEMPTS_PER_CITY) {
                    return new Result(entries, "The march slots kept filling up before " + target);
                }
                if (!host.returnToMap()) {
                    return new Result(entries, "The world map did not come back before " + target);
                }
                if (host.isUnderThreat()) {
                    return new Result(entries, "A hostile march was on its way to this city before " + target);
                }
                if (!awaitSlot(host)) {
                    return new Result(entries, "No march slot became free before " + target);
                }
                if (!host.moveMapTo(target)) {
                    return new Result(entries, "The map did not move to " + target);
                }
                outcome = inspect(host, target);
                if (outcome != null) {
                    break;
                }
                int price = host.meatPrice();
                if (price < 0 || price > MAX_MEAT) {
                    return new Result(entries, "The price for " + target + " was not a normal amount of meat");
                }
                if (price < minimumLevel * MEAT_PER_LEVEL) {
                    outcome = Outcome.BELOW_MINIMUM_FURNACE;
                    break;
                }
                host.confirmScout();
                Confirmed confirmed = awaitConfirmed(host);
                if (confirmed == Confirmed.UNKNOWN) {
                    return new Result(entries, "The scout to " + target + " could not be confirmed");
                }
                outcome = confirmed == Confirmed.MAP ? Outcome.SENT : null;
            }
            Entry entry = new Entry(target, outcome);
            entries.add(entry);
            host.settled(entry);
        }
        host.returnToMap();
        return new Result(entries, null);
    }

    /** Opens the scout window. Returns {@code null} when it is ready to confirm. */
    private static Outcome inspect(Host host, ScoutTarget target) {
        host.openCity();
        await(host, () -> host.card(target) == Card.SCOUT_READY);
        switch (host.card(target)) {
            case CLOSED, OTHER_POSITION -> {
                return Outcome.NOT_THERE;
            }
            case OTHER_ALLIANCE -> {
                return Outcome.OTHER_ALLIANCE;
            }
            case SCOUT_INACTIVE -> {
                return Outcome.NOT_OFFERED;
            }
            case SCOUT_READY -> host.tapScout();
        }
        await(host, () -> host.window(target) != Window.CLOSED);
        return switch (host.window(target)) {
            case SHIELDED -> Outcome.SHIELDED;
            case CLOSED -> Outcome.UNREADABLE;
            case SCOUT -> null;
        };
    }

    private static Confirmed awaitConfirmed(Host host) {
        Confirmed[] seen = {Confirmed.UNKNOWN};
        await(host, () -> (seen[0] = host.confirmed()) != Confirmed.UNKNOWN);
        return seen[0];
    }

    private static boolean awaitSlot(Host host) {
        for (int check = 1; check <= SLOT_CHECKS; check++) {
            if (host.hasFreeSlot()) {
                return true;
            }
            host.sleep(SLOT_CHECK_MS);
        }
        return false;
    }

    private static boolean await(Host host, BooleanSupplier condition) {
        for (int check = 1; check <= SETTLE_CHECKS; check++) {
            host.sleep(CHECK_MS);
            if (condition.getAsBoolean()) {
                return true;
            }
        }
        return false;
    }
}
