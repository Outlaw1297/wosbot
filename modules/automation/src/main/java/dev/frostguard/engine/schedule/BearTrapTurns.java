package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.error.TaskPreemptedException;
import dev.frostguard.engine.service.ScheduleService;

/**
 * Lets accounts take turns in the same Bear Trap. Accounts on one emulator alternate there. When
 * more emulators play than may run at once, all of them share the emulator slots instead.
 */
public final class BearTrapTurns {

    private static final Logger log = LoggerFactory.getLogger(BearTrapTurns.class);
    private static final ConcurrentHashMap<String, BearTrapTurnOrder> BY_EMULATOR = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, Long> LAST_HOLDER = new ConcurrentHashMap<>();

    private static Clock clock = Clock.systemUTC();
    private static Supplier<List<AccountDescriptor>> roster = ProfileRosterCache::accounts;
    private static Predicate<AccountDescriptor> canPlay = BearTrapTurns::queueCanPlay;
    private static volatile BearTrapFleets fleets = liveFleets();

    /** Times of the trap an account is taking turns in. */
    public record Window(int trap, Instant activation, Instant end) {
    }

    private BearTrapTurns() {
    }

    public static boolean enabled(AccountDescriptor profile) {
        return flag(profile, ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL)
                && flag(profile, ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL);
    }

    /** The account whose turn it is, or empty when no turn-taking event is on for that emulator. */
    static Optional<Long> holder(String emulator) {
        if (emulator == null || emulator.isBlank()) {
            return Optional.empty();
        }
        Optional<BearTrapFleetOrder> fleet = fleets.on(emulator, clock);
        if (fleet.isPresent()) {
            return fleet.get().holder(emulator);
        }
        List<AccountDescriptor> ready = readyAccounts(emulator);
        if (ready.isEmpty()) {
            return Optional.empty();
        }
        Optional<BearTrapTurnOrder.Event> event =
                BearTrapParticipationSchedule.turnEvent(ready.get(0), clock);
        if (event.isEmpty()) {
            return Optional.empty();
        }
        Optional<Long> holder = order(emulator).holder(ids(ready), event.get(), clock.instant());
        holder.ifPresent(id -> reportChange(emulator, ready, id));
        return holder;
    }

    public static boolean holdsTurn(AccountDescriptor profile) {
        return enabled(profile) && holder(profile.getEmulatorNumber())
                .filter(profile.getId()::equals).isPresent();
    }

    /** True while this emulator takes part in a trap shared across emulators, with or without a turn now. */
    static boolean sharesSlots(String emulator) {
        return emulator != null && !emulator.isBlank() && fleets.on(emulator, clock).isPresent();
    }

    static boolean tookPart(AccountDescriptor profile) {
        return order(profile).tookPart(profile.getId())
                || fleets.latest(profile.getId()).map(shared -> shared.tookPart(profile.getId())).orElse(false);
    }

    static void rememberChoice(AccountDescriptor profile) {
        BearTrapChoices.remember(profile, clock);
    }

    /** True once per account that has a turn in a shared trap and still waits for a slot. */
    static boolean slotWanted() {
        return fleets.claimYield(clock);
    }

    /** True while this account shares the emulator slots with accounts on other emulators. */
    public static boolean sharesSlots(AccountDescriptor profile) {
        return fleet(profile).isPresent();
    }

    static int fleetLeadMinutes(Instant activation, Clock at) {
        return fleets.leadMinutes(activation, at);
    }

    static int fleetLeadMinutes(AccountDescriptor profile, Clock at) {
        return BearTrapParticipationSchedule.activation(profile, at)
                .map(activation -> fleets.leadMinutes(activation, at))
                .orElse(0);
    }

    /** The trap this account may prepare for or play now, including the early arrival. */
    public static Optional<Window> window(AccountDescriptor profile) {
        if (!enabled(profile)) {
            return Optional.empty();
        }
        return BearTrapParticipationSchedule.turnEvent(profile, clock)
                .map(event -> new Window(
                        BearTrapChoices.chosen(profile, clock).map(BearTrapPlanner.Occurrence::trap)
                                .orElseGet(() -> BearTrapParticipationSchedule.selectedTrapNumber(profile)),
                        event.activation(), event.end()));
    }

    /** True when a missed deadline gave this account's turn to another one. */
    static boolean turnPassed(AccountDescriptor profile) {
        if (!enabled(profile) || holdsTurn(profile)) {
            return false;
        }
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        return fleet.isPresent()
                ? fleet.get().wasPassedOver(profile.getId())
                : order(profile).wasPassedOver(profile.getId());
    }

    /** Stops a sign-in or a trap turn that has outlasted its deadline. Other tasks are never stopped. */
    static void requireTurn(AccountDescriptor profile, TpDailyTaskEnum task) {
        if ((task == TpDailyTaskEnum.INITIALIZE || task == TpDailyTaskEnum.BEAR_TRAP) && turnPassed(profile)) {
            throw TaskPreemptedException.because("the Bear Trap turn went to another account after its time limit");
        }
    }

    public static void begin(AccountDescriptor profile) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().begin(profile.getId(), clock.instant());
        } else {
            order(profile).begin(profile.getId(), clock.instant());
        }
    }

    public static void prepared(AccountDescriptor profile) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().prepared(profile.getId(), clock.instant());
        } else {
            order(profile).prepared(profile.getId(), clock.instant());
        }
    }

    public static boolean isPrepared(AccountDescriptor profile) {
        return fleet(profile).map(shared -> shared.isPrepared(profile.getId()))
                .orElseGet(() -> order(profile).isPrepared(profile.getId()));
    }

    /** Remembers that troops were still on their way when the account left. */
    public static void troopsReturning(AccountDescriptor profile, boolean returning) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().troopsReturning(profile.getId(), returning);
        } else {
            order(profile).troopsReturning(profile.getId(), returning);
        }
    }

    public static boolean troopsReturning(AccountDescriptor profile) {
        return fleet(profile).map(shared -> shared.troopsReturning(profile.getId()))
                .orElseGet(() -> order(profile).troopsReturning(profile.getId()));
    }

    /** Remembers that pet skills were left for a later visit. */
    public static void petsPending(AccountDescriptor profile, boolean pending) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().petsPending(profile.getId(), pending);
        } else {
            order(profile).petsPending(profile.getId(), pending);
        }
    }

    public static boolean petsPending(AccountDescriptor profile) {
        return fleet(profile).map(shared -> shared.petsPending(profile.getId()))
                .orElseGet(() -> order(profile).petsPending(profile.getId()));
    }

    public static boolean peerReady(AccountDescriptor profile) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            return fleet.get().successor(profile.getId(), clock.instant()).isPresent();
        }
        return !peers(profile).isEmpty();
    }

    /** True when the next turn needs a cold start of another emulator. */
    public static boolean nextIsOnAnotherEmulator(AccountDescriptor profile) {
        return fleet(profile).flatMap(shared -> shared.successor(profile.getId(), clock.instant()))
                .filter(next -> !next.emulator().equals(profile.getEmulatorNumber()))
                .isPresent();
    }

    public static boolean peerNeedsPreparation(AccountDescriptor profile) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            return fleet.get().successorNeedsPreparation(profile.getId(), clock.instant());
        }
        BearTrapTurnOrder order = order(profile);
        return peers(profile).stream().anyMatch(other -> !order.isPrepared(other));
    }

    /** Accounts that would really get the next turn; one that keeps failing to sign in is not waited for. */
    private static List<Long> peers(AccountDescriptor profile) {
        return order(profile).withoutBenched(ids(readyAccounts(profile.getEmulatorNumber()))).stream()
                .filter(other -> !other.equals(profile.getId()))
                .toList();
    }

    public static void finish(AccountDescriptor profile) {
        finish(profile, false);
    }

    /** @param failed whether the visit stopped on an unexpected problem */
    public static void finish(AccountDescriptor profile, boolean failed) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().finish(profile.getId(), failed, clock.instant());
            fleets.changed();
            return;
        }
        order(profile).finish(profile.getId(), ids(readyAccounts(profile.getEmulatorNumber())), clock.instant());
    }

    public static void rallyOut(AccountDescriptor profile, long seconds) {
        Instant backAt = clock.instant().plusSeconds(seconds);
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            fleet.get().rallyOut(profile.getId(), backAt);
        } else {
            order(profile).rallyOut(profile.getId(), backAt);
        }
    }

    public static boolean ownRallyOut(AccountDescriptor profile) {
        return fleet(profile).map(shared -> !shared.untilRallyBack(profile.getId(), clock.instant()).isZero())
                .orElseGet(() -> order(profile).ownRallyOut(profile.getId(), clock.instant()));
    }

    public static Duration untilOwnRallyBack(AccountDescriptor profile) {
        return fleet(profile).map(shared -> shared.untilRallyBack(profile.getId(), clock.instant()))
                .orElseGet(() -> order(profile).untilRallyBack(profile.getId(), clock.instant()));
    }

    /** Time until another account can call its next rally, or empty when no other account calls any. */
    public static Optional<Duration> untilPeerCanCall(AccountDescriptor profile) {
        Optional<BearTrapFleetOrder> fleet = fleet(profile);
        if (fleet.isPresent()) {
            return fleet.get().untilOtherCanCall(profile.getId(), clock.instant());
        }
        BearTrapTurnOrder order = order(profile);
        List<Long> callers = ids(readyAccounts(profile.getEmulatorNumber()).stream()
                .filter(account -> flag(account, ConfigurationKeyEnum.BEAR_TRAP_CALL_RALLY_BOOL))
                .toList());
        return peers(profile).stream()
                .filter(callers::contains)
                .map(other -> order.untilRallyBack(other, clock.instant()))
                .min(Comparator.naturalOrder());
    }

    /** True once per event for an account that took part in it. */
    public static boolean leave(AccountDescriptor profile) {
        boolean shared = profile.getId() != null
                && fleets.latest(profile.getId()).map(order -> order.leave(profile.getId())).orElse(false);
        return order(profile).leave(profile.getId()) || shared;
    }

    /** True after a trap shared across emulators has ended for an account that was part of it. */
    static boolean sharedTrapOver(AccountDescriptor profile) {
        return enabled(profile) && profile.getId() != null
                && fleets.latest(profile.getId()).filter(order -> !clock.instant().isBefore(order.end())).isPresent()
                && window(profile).isEmpty();
    }

    private static Optional<BearTrapFleetOrder> fleet(AccountDescriptor profile) {
        return enabled(profile) && profile.getId() != null ? fleets.of(profile.getId(), clock) : Optional.empty();
    }

    private static BearTrapTurnOrder order(AccountDescriptor profile) {
        return order(profile.getEmulatorNumber());
    }

    private static BearTrapTurnOrder order(String emulator) {
        return BY_EMULATOR.computeIfAbsent(emulator, ignored -> new BearTrapTurnOrder());
    }

    private static List<AccountDescriptor> readyAccounts(String emulator) {
        if (emulator == null || emulator.isBlank()) {
            return List.of();
        }
        return roster.get().stream()
                .filter(account -> account != null && account.getId() != null)
                .filter(account -> Boolean.TRUE.equals(account.getEnabled()))
                .filter(account -> emulator.equals(account.getEmulatorNumber()))
                .filter(BearTrapTurns::enabled)
                .filter(account -> BearTrapParticipationSchedule.turnEvent(account, clock).isPresent())
                .filter(canPlay)
                .sorted(Comparator.comparingLong(BearTrapTurns::priority).reversed()
                        .thenComparingLong(AccountDescriptor::getId))
                .toList();
    }

    private static TaskQueue queueOf(AccountDescriptor account) {
        TaskDispatcher coordinator = ScheduleService.obtain().getCoordinator();
        return coordinator == null ? null : coordinator.getQueue(account.getId());
    }

    private static boolean queueCanPlay(AccountDescriptor account) {
        TaskQueue queue = queueOf(account);
        return queue != null && queue.isActive() && !queue.isPaused()
                && BearTrapOutsideHours.nextOpening(
                        account, LocalDateTime.now(clock.withZone(ZoneId.systemDefault()))).isEmpty();
    }

    /** Called under the slot lock, so nothing here may wait for that lock or for a queue's monitor. */
    private static BearTrapFleets liveFleets() {
        return new BearTrapFleets(ProfileRosterCache::accounts, BearTrapTurns::queueCanPlay,
                account -> {
                    TaskQueue queue = queueOf(account);
                    return queue != null && queue.holdsSlot();
                },
                () -> EmulatorController.getInstance().configuredMaxRunningEmulators(),
                () -> EmulatorController.getInstance().startsOneEmulatorAtATime(),
                BearTrapFleets.REFRESH);
    }

    private static void reportChange(String emulator, List<AccountDescriptor> ready, Long id) {
        if (!id.equals(LAST_HOLDER.put(emulator, id))) {
            ready.stream().filter(account -> id.equals(account.getId())).findFirst()
                    .ifPresent(account -> log.info("{} - Bear Trap turn on emulator {} ({} account(s) taking turns)",
                            account.getName(), emulator, ready.size()));
        }
    }

    private static List<Long> ids(List<AccountDescriptor> accounts) {
        return accounts.stream().map(AccountDescriptor::getId).toList();
    }

    private static long priority(AccountDescriptor account) {
        return account.getPriority() == null ? 0L : account.getPriority();
    }

    private static boolean flag(AccountDescriptor profile, ConfigurationKeyEnum key) {
        return profile != null && Boolean.TRUE.equals(profile.getConfig(key, Boolean.class));
    }

    /** Test hook: replaces the clock, the accounts and their queue state. */
    public static void useForTest(Clock testClock, Supplier<List<AccountDescriptor>> accounts,
            Predicate<AccountDescriptor> playable) {
        useForTest(testClock, accounts, playable, account -> true, Integer.MAX_VALUE);
    }

    /** Test hook: as above, with a limit on the emulators that run at once. */
    public static void useForTest(Clock testClock, Supplier<List<AccountDescriptor>> accounts,
            Predicate<AccountDescriptor> playable, Predicate<AccountDescriptor> holdsSlot, int slots) {
        reset();
        clock = testClock;
        roster = accounts;
        canPlay = playable;
        fleets = new BearTrapFleets(accounts, playable, holdsSlot, () -> slots, () -> true, Duration.ZERO);
        BearTrapChoices.useForTest(accounts, Math.min(slots, 1000), true);
    }

    /** Test hook: forgets every event and restores the live sources. */
    public static void reset() {
        BY_EMULATOR.clear();
        LAST_HOLDER.clear();
        clock = Clock.systemUTC();
        roster = ProfileRosterCache::accounts;
        canPlay = BearTrapTurns::queueCanPlay;
        fleets = liveFleets();
        BearTrapChoices.reset();
    }
}
