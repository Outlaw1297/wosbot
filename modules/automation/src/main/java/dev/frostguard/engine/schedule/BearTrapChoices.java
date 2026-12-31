package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import dev.frostguard.api.configs.BearTrapChoiceEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.schedule.BearTrapPlanner.Account;
import dev.frostguard.engine.schedule.BearTrapPlanner.Choice;
import dev.frostguard.engine.schedule.BearTrapPlanner.Occurrence;
import dev.frostguard.engine.schedule.BearTrapPlanner.State;
import dev.frostguard.engine.service.ConfigService;

/** Applies {@link BearTrapPlanner} to the configured accounts and keeps each one's lock across restarts. */
public final class BearTrapChoices {

    private static final Logger log = LoggerFactory.getLogger(BearTrapChoices.class);
    private static final Duration REFRESH = Duration.ofSeconds(2);

    private static volatile BearTrapChoices current = live();

    private final Supplier<List<AccountDescriptor>> roster;
    private final IntSupplier capacity;
    private final BiConsumer<AccountDescriptor, String> store;
    private final Duration refresh;
    /** Newer than the cached roster right after a write. */
    private final Map<Long, State> written = new ConcurrentHashMap<>();
    private final Object writes = new Object();

    private Map<Long, Choice> plan = Map.of();
    private Instant plannedAt;

    private BearTrapChoices(Supplier<List<AccountDescriptor>> roster, IntSupplier capacity,
            BiConsumer<AccountDescriptor, String> store, Duration refresh) {
        this.roster = roster;
        this.capacity = capacity;
        this.store = store;
        this.refresh = refresh;
    }

    private static BearTrapChoices live() {
        return new BearTrapChoices(ProfileRosterCache::accounts,
                () -> BearTrapPlanner.capacity(
                        EmulatorController.getInstance().configuredMaxRunningEmulators(),
                        EmulatorController.getInstance().startsOneEmulatorAtATime()),
                (account, value) -> {
                    if (!ConfigService.obtain().writeAccountSetting(
                            account, ConfigurationKeyEnum.BEAR_TRAP_LOCK_STRING, value)) {
                        log.warn("{} - Could not save the Bear Trap lock '{}'; it holds until the bot restarts",
                                account.getName(), value);
                    }
                },
                REFRESH);
    }

    static void useForTest(Supplier<List<AccountDescriptor>> roster, int slots, boolean oneStartAtATime) {
        current = new BearTrapChoices(roster, () -> BearTrapPlanner.capacity(slots, oneStartAtATime),
                (account, value) -> account.setConfig(ConfigurationKeyEnum.BEAR_TRAP_LOCK_STRING, value),
                Duration.ZERO);
    }

    static void reset() {
        current = live();
    }

    /** Only accounts that take turns follow the schedule strictly enough to choose between traps. */
    public static boolean flexible(AccountDescriptor profile) {
        return profile != null && profile.getId() != null && BearTrapTurns.enabled(profile)
                && mode(profile).flexible() && anchors(profile).size() == 2;
    }

    static Optional<Occurrence> chosen(AccountDescriptor profile, Clock clock) {
        if (!flexible(profile)) {
            return Optional.empty();
        }
        return Optional.ofNullable(current.plan(clock.instant()).get(profile.getId())).map(Choice::occurrence);
    }

    /** Saves the planned trap, so that a trap that passes without a march counts as missed. */
    static void remember(AccountDescriptor profile, Clock clock) {
        if (!flexible(profile)) {
            return;
        }
        BearTrapChoices choices = current;
        Instant now = clock.instant();
        Choice choice = choices.plan(now).get(profile.getId());
        if (choice == null) {
            return;
        }
        synchronized (choices.writes) {
            State before = choices.state(profile);
            State settled = before.settled(now);
            State after = new State(settled.lock(), choice.occurrence(), settled.missed());
            if (!after.equals(before)) {
                choices.save(profile, after);
                log.info("{} - Next Bear Trap is {} at {} ({})", profile.getName(),
                        choice.occurrence().trap(), choice.occurrence().start(), describe(choice.reason()));
            }
        }
    }

    public static boolean locked(AccountDescriptor profile, int trap, Instant start) {
        return new Occurrence(trap, start).equals(current.state(profile).lock());
    }

    /**
     * Records the lock before a march is sent, so that an unknown outcome counts as locked.
     *
     * @return undoes the record when the game clearly refused the march
     */
    public static Runnable lock(AccountDescriptor profile, int trap, Instant start) {
        // Recorded in every mode, so that turning the choice on later still respects the cooldown.
        if (profile == null || profile.getId() == null) {
            return () -> { };
        }
        BearTrapChoices choices = current;
        Occurrence occurrence = new Occurrence(trap, start);
        synchronized (choices.writes) {
            State before = choices.state(profile);
            if (occurrence.equals(before.lock())) {
                return () -> { };
            }
            choices.save(profile, before.lockedTo(occurrence));
            log.info("{} - Locked to Bear Trap {} at {} for {} hours", profile.getName(), trap, start,
                    BearTrapPlanner.CYCLE.toHours());
            return () -> {
                synchronized (choices.writes) {
                    State now = choices.state(profile);
                    if (occurrence.equals(now.lock())) {
                        choices.save(profile, new State(before.lock(), now.planned(), before.missed()));
                        log.info("{} - No march was sent; the lock to Bear Trap {} is lifted",
                                profile.getName(), trap);
                    }
                }
            };
        }
    }

    /** True while the other trap of this account is open too and a join could lock it there. */
    public static boolean otherTrapOpen(AccountDescriptor profile, int trap, Instant now) {
        if (!flexible(profile)) {
            return false;
        }
        int other = trap == 1 ? 2 : 1;
        return !now.isBefore(BearTrapPlanner.next(anchors(profile).get(other), other, now).start());
    }

    private synchronized Map<Long, Choice> plan(Instant now) {
        if (plannedAt == null || refresh.isZero() || now.isBefore(plannedAt)
                || !now.isBefore(plannedAt.plus(refresh))
                || plan.values().stream().anyMatch(choice -> choice.occurrence().over(now))) {
            List<Account> accounts = roster.get().stream()
                    .filter(account -> account != null && account.getId() != null
                            && Boolean.TRUE.equals(account.getEnabled())
                            && Boolean.TRUE.equals(account.getConfig(
                                    ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, Boolean.class)))
                    .sorted(Comparator.comparingLong(BearTrapChoices::priority).reversed()
                            .thenComparingLong(AccountDescriptor::getId))
                    .map(this::account)
                    .toList();
            plan = accounts.stream().anyMatch(Account::flexible)
                    ? BearTrapPlanner.plan(accounts, capacity.getAsInt(), now)
                    : Map.of();
            plannedAt = now;
        }
        return plan;
    }

    private Account account(AccountDescriptor profile) {
        boolean flexible = flexible(profile);
        return new Account(profile.getId(), String.valueOf(profile.getEmulatorNumber()),
                flexible ? mode(profile) : BearTrapChoiceEnum.SELECTED,
                BearTrapParticipationSchedule.selectedTrapNumber(profile),
                anchors(profile), flexible ? state(profile) : State.EMPTY);
    }

    private State state(AccountDescriptor profile) {
        State latest = profile.getId() == null ? null : written.get(profile.getId());
        return latest != null ? latest
                : State.parse(profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_LOCK_STRING, String.class));
    }

    private void save(AccountDescriptor profile, State state) {
        written.put(profile.getId(), state);
        store.accept(profile, state.format());
        synchronized (this) {
            plannedAt = null;
        }
    }

    private static BearTrapChoiceEnum mode(AccountDescriptor profile) {
        return BearTrapChoiceEnum.parse(profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_CHOICE_STRING, String.class));
    }

    private static Map<Integer, Instant> anchors(AccountDescriptor profile) {
        Map<Integer, Instant> anchors = new HashMap<>();
        for (int trap = 1; trap <= 2; trap++) {
            int number = trap;
            BearTrapParticipationSchedule.configuredActivation(profile, BearTrapParticipationSchedule.scheduleKey(trap))
                    .ifPresent(at -> anchors.put(number, at.toInstant(ZoneOffset.UTC)));
        }
        return anchors;
    }

    private static long priority(AccountDescriptor account) {
        return account.getPriority() == null ? 0L : account.getPriority();
    }

    private static String describe(BearTrapPlanner.Reason reason) {
        return switch (reason) {
            case SELECTED, PREFERRED -> "the selected trap";
            case LOCKED -> "already locked to it";
            case PLANNED -> "as planned";
            case AFTER_MISS -> "fallback after a missed trap";
            case OVERFLOW -> "fallback because the selected trap is full";
            case SOONEST -> "the soonest trap with room";
            case NO_ROOM -> "both traps look full, trying anyway";
        };
    }
}
