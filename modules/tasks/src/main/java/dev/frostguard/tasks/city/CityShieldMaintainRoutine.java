package dev.frostguard.tasks.city;

import java.time.Duration;
import java.time.LocalDateTime;

import dev.frostguard.api.configs.CityShieldDurationEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.schedule.CityShieldSchedule;
import dev.frostguard.engine.service.CityShieldService;

/**
 * Keeps a city shield active whenever the account queue runs and the city is unprotected.
 */
public class CityShieldMaintainRoutine extends CityShieldRoutineBase {

    public CityShieldMaintainRoutine(AccountDescriptor profile, TpDailyTaskEnum type) {
        super(profile, type);
    }

    @Override
    protected void execute() {
        setRecurring(true);
        CityShieldDurationEnum duration = CityShieldSchedule.duration(getProfile());
        LocalDateTime now = LocalDateTime.now();

        EnsureOutcome outcome = ensureShield(duration, null);
        closePanel();

        switch (outcome.result()) {
            case ALREADY_ACTIVE, APPLIED -> {
                LocalDateTime next = rescheduleFromRemaining(now, outcome.remaining());
                reschedule(next);
                logInfo("City shield maintain: "
                        + (outcome.result() == EnsureResult.APPLIED ? "applied " : "already active ")
                        + duration.label()
                        + "; remaining=" + CityShieldService.formatRemaining(outcome.remaining())
                        + "; next=" + next.format(DATETIME_FORMATTER));
            }
            case INVENTORY_EMPTY -> {
                LocalDateTime next = CityShieldSchedule.applyFailedRetry(now);
                reschedule(next);
                logWarning("City shield maintain: configured " + duration.label()
                        + " Use control unavailable (empty or gem-only); retry "
                        + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("maintain-inventory-empty"));
                publishStatus(null);
            }
            case OPEN_FAILED -> {
                LocalDateTime next = CityShieldSchedule.openFailedRetry(now);
                reschedule(next);
                logWarning("City shield maintain: City Bonus open failed; retry "
                        + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("maintain-open-failed"));
            }
            case VERIFY_FAILED -> {
                LocalDateTime next = CityShieldSchedule.applyFailedRetry(now);
                reschedule(next);
                logWarning("City shield maintain: apply/verify failed; retry "
                        + next.format(DATETIME_FORMATTER) + "; "
                        + captureFailure("maintain-verify-failed"));
            }
        }
    }
}
