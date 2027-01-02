package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.CityShieldSchedule;
import dev.frostguard.engine.service.CityShieldService;

/**
 * Holds city shield cover from a configured UTC start through the next UTC midnight,
 * then advances the start by the configured cooldown days.
 */
public class CityShieldEventRoutine extends CityShieldRoutineBase {

    public CityShieldEventRoutine(AccountDescriptor profile, TpDailyTaskEnum type) {
        super(profile, type);
    }

    @Override
    protected void execute() {
        setRecurring(true);
        var planOpt = CityShieldSchedule.resolveEvent(getProfile());
        if (planOpt.isEmpty()) {
            setRecurring(false);
            clearSchedule();
            logWarning("City shield event: UTC start incomplete; not running");
            return;
        }

        CityShieldSchedule.EventPlan plan = planOpt.get();
        LocalDateTime nowUtc = LocalDateTime.now(ZoneOffset.UTC);
        LocalDateTime nowLocal = LocalDateTime.now();

        if (!plan.insideWindow()) {
            reschedule(plan.nextRun());
            logInfo("City shield event: waiting until window start "
                    + plan.startUtc().format(DATETIME_FORMATTER) + " UTC");
            return;
        }

        CityShieldDurationEnum duration = CityShieldSchedule.duration(getProfile());
        Duration coverNeeded = Duration.between(nowUtc, plan.endUtc());
        if (coverNeeded.isNegative()) {
            coverNeeded = Duration.ZERO;
        }

        EnsureOutcome outcome = ensureShield(duration, coverNeeded);
        closePanel();
        recallGatherMarchesForSvs();

        switch (outcome.result()) {
            case ALREADY_ACTIVE, APPLIED -> {
                if (outcome.remaining() != null
                        && outcome.remaining().compareTo(coverNeeded) >= 0) {
                    advanceAfterWindow(plan);
                    return;
                }
                LocalDateTime next = rescheduleFromRemaining(nowLocal, outcome.remaining());
                if (next.isAfter(plan.endUtc()
                        .atZone(ZoneOffset.UTC)
                        .withZoneSameInstant(java.time.ZoneId.systemDefault())
                        .toLocalDateTime())) {
                    advanceAfterWindow(plan);
                    return;
                }
                reschedule(next);
                logInfo("City shield event: holding cover until "
                        + plan.endUtc().format(DATETIME_FORMATTER) + " UTC; remaining="
                        + CityShieldService.formatRemaining(outcome.remaining())
                        + "; next=" + next.format(DATETIME_FORMATTER));
            }
            case INVENTORY_EMPTY -> {
                LocalDateTime next = CityShieldSchedule.applyFailedRetry(nowLocal);
                if (!next.atZone(java.time.ZoneId.systemDefault())
                        .withZoneSameInstant(ZoneOffset.UTC)
                        .toLocalDateTime()
                        .isBefore(plan.endUtc())) {
                    advanceAfterWindow(plan);
                    logWarning("City shield event: inventory empty near window end; advancing cooldown; "
                            + captureFailure("event-inventory-empty"));
                    return;
                }
                reschedule(next);
                logWarning("City shield event: configured " + duration.label()
                        + " unavailable; retry " + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("event-inventory-empty"));
            }
            case OPEN_FAILED -> {
                LocalDateTime next = CityShieldSchedule.openFailedRetry(nowLocal);
                reschedule(next);
                logWarning("City shield event: City Bonus open failed; retry "
                        + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("event-open-failed"));
            }
            case VERIFY_FAILED -> {
                LocalDateTime next = CityShieldSchedule.applyFailedRetry(nowLocal);
                reschedule(next);
                logWarning("City shield event: apply/verify failed; retry "
                        + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("event-verify-failed"));
            }
        }
    }

    private void recallGatherMarchesForSvs() {
        if (!Boolean.TRUE.equals(getProfile().getConfig(
                ConfigurationKeyEnum.GATHER_TASK_BOOL, Boolean.class))) {
            return;
        }
        var queue = scheduleService.getCoordinator().getQueue(getProfile().getId());
        if (queue == null) {
            logWarning("City shield event: Gather is enabled but no queue was available to recall marches");
            return;
        }
        queue.runNow(TpDailyTaskEnum.GATHER_RESOURCES, true);
        logInfo("City shield event: Gather queued now to recall marches for the SvS window");
    }

    private void advanceAfterWindow(CityShieldSchedule.EventPlan plan) {
        LocalDateTime nextStart = CityShieldSchedule.advanceStart(plan.startUtc(), plan.cooldownDays());
        getProfile().setConfig(
                ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING,
                CityShieldSchedule.formatPersisted(nextStart));
        LocalDateTime nextRun = nextStart
                .atZone(ZoneOffset.UTC)
                .withZoneSameInstant(java.time.ZoneId.systemDefault())
                .toLocalDateTime();
        reschedule(nextRun);
        logInfo("City shield event: window complete; next start "
                + nextStart.format(DATETIME_FORMATTER) + " UTC ("
                + plan.cooldownDays() + "d cooldown)");
    }
}
