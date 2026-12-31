package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Collection;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Supplier;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.service.CityShieldService;

/**
 * Decides from one profile's queued tasks whether it may pass the emulator slot queue.
 * Settings alone are not enough: a shield task that waits for its retry, or a Bear Trap
 * task already moved to the next trap, has no use for an early slot.
 */
final class QueuedWorkUrgency implements SlotUrgency.Source {

    /** An idle profile asks for a slot one minute before its next task. */
    static final Duration SHIELD_LOOKAHEAD = Duration.ofMinutes(1);

    private final Supplier<AccountDescriptor> available;
    private final Supplier<AccountDescriptor> profile;
    private final Collection<DelayedTask> backlog;
    private final Consumer<String> report;
    private final UrgentSlotAllowance allowance = new UrgentSlotAllowance();
    private volatile Clock clock = Clock.systemUTC();
    private volatile Instant trapEnd;
    private volatile boolean unlimited;

    /**
     * @param available the profile, or null while it cannot run anything
     */
    QueuedWorkUrgency(Supplier<AccountDescriptor> profile, Supplier<AccountDescriptor> available,
            Collection<DelayedTask> backlog, Consumer<String> report) {
        this.profile = profile;
        this.available = available;
        this.backlog = backlog;
        this.report = report;
    }

    void useClock(Clock clock) {
        this.clock = clock;
    }

    @Override
    public SlotUrgency current() {
        AccountDescriptor account = available.get();
        if (account == null || account.getId() == null) {
            return SlotUrgency.NONE;
        }
        Clock now = clock;
        Optional<Instant> trap = trapEnd(account, now);
        // Across emulators every visit needs a new slot, and the turn order itself sits out failing accounts.
        unlimited = trap.isPresent() && BearTrapTurns.sharesSlots(account);
        if (trap.isPresent() && (unlimited || allowance.trapAvailable(trap.get()))) {
            trapEnd = trap.get();
            return SlotUrgency.BEAR_TRAP;
        }
        if (shieldDue(account, now) && allowance.shieldAvailable(now.instant(), shieldExpiry(account))) {
            return SlotUrgency.CITY_SHIELD;
        }
        return SlotUrgency.NONE;
    }

    @Override
    public void granted(SlotUrgency urgency) {
        AccountDescriptor account = profile.get();
        boolean usedUp = switch (urgency) {
            case BEAR_TRAP -> !unlimited && trapEnd != null && allowance.useTrap(trapEnd);
            case CITY_SHIELD -> allowance.useShield(clock.instant(), shieldExpiry(account),
                    CityShieldSchedule.reapplyLead(account));
            case NONE -> false;
        };
        if (usedUp) {
            report.accept("Used " + UrgentSlotAllowance.LIMIT + " priority slots for " + urgency.label()
                    + ". Later attempts wait in the normal order "
                    + (urgency == SlotUrgency.BEAR_TRAP
                            ? "for the rest of this trap."
                            : "until a shield is confirmed or "
                                    + UrgentSlotAllowance.SHIELD_RECOVERY.toHours() + " hours have passed."));
        }
    }

    private Optional<Instant> trapEnd(AccountDescriptor account, Clock now) {
        Instant due = dueAt(TpDailyTaskEnum.BEAR_TRAP);
        if (due == null || !BearTrapParticipationSchedule.shouldClaimEmulatorNow(account, now)) {
            return Optional.empty();
        }
        // After its first run the task is scheduled at preparation start, without the early
        // arrival, so any time before the end of this trap counts.
        return BearTrapParticipationSchedule.turnEvent(account, now)
                .map(BearTrapTurnOrder.Event::end)
                .filter(due::isBefore);
    }

    private boolean shieldDue(AccountDescriptor account, Clock now) {
        return shieldDue(account, TpDailyTaskEnum.CITY_SHIELD_EVENT, now)
                || shieldDue(account, TpDailyTaskEnum.CITY_SHIELD_MAINTAIN, now);
    }

    private boolean shieldDue(AccountDescriptor account, TpDailyTaskEnum task, Clock now) {
        Instant due = dueAt(task);
        if (due == null) {
            return false;
        }
        Duration untilDue = Duration.between(now.instant(), due);
        if (untilDue.compareTo(SHIELD_LOOKAHEAD) > 0) {
            return false;
        }
        if (untilDue.isNegative()) {
            untilDue = Duration.ZERO;
        }
        return CityShieldSchedule.urgentForSlot(
                        account, task == TpDailyTaskEnum.CITY_SHIELD_EVENT, untilDue, now)
                && !BearTrapProtectionPolicy.evaluateTask(account, task, now).blocked();
    }

    private Instant dueAt(TpDailyTaskEnum kind) {
        for (DelayedTask task : backlog) {
            LocalDateTime scheduled = task.getScheduled();
            if (task.getTpTask() == kind && scheduled != null) {
                return scheduled.atZone(ZoneId.systemDefault()).toInstant();
            }
        }
        return null;
    }

    private static Instant shieldExpiry(AccountDescriptor account) {
        return CityShieldService.getServices().expiresAt(account.getId()).orElse(null);
    }
}
