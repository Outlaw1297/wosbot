package dev.frostguard.engine.schedule;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.Optional;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.helper.BearTrapHelper;
import dev.frostguard.engine.helper.TimeWindowHelper.WindowState;

/** Resolves the selected Bear Trap participation timer into a queue schedule. */
public final class BearTrapParticipationSchedule {

    private static final int DEFAULT_TRAP_NUMBER = 1;
    private static final int DEFAULT_PREPARATION_MINUTES = 10;
    private static final int DEFAULT_PRIORITY_LEAD_MINUTES = 8;
    private static final int MAX_PRIORITY_LEAD_MINUTES = 60;
    private static final int TRAP_DURATION_MINUTES = 30;
    public static final int URGENT_TASK_PRIORITY = 930;

    private static final DateTimeFormatter CONFIG_DATE_TIME =
            DateTimeFormatter.ofPattern("dd-MM-uuuu HH:mm");

    private BearTrapParticipationSchedule() {
    }

    public static Optional<Plan> resolve(AccountDescriptor profile) {
        return resolve(profile, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static Optional<Plan> resolve(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (profile == null) {
            return Optional.empty();
        }

        int trapNumber = selectedTrapNumber(profile);
        Optional<LocalDateTime> configuredActivation = configuredActivation(profile, scheduleKey(trapNumber));
        Optional<BearTrapPlanner.Occurrence> chosen = BearTrapChoices.chosen(profile, clock);
        if (chosen.isPresent()) {
            trapNumber = chosen.get().trap();
            configuredActivation = Optional.of(LocalDateTime.ofInstant(chosen.get().start(), ZoneOffset.UTC));
        }
        ConfigurationKeyEnum scheduleKey = scheduleKey(trapNumber);
        if (configuredActivation.isEmpty()) {
            return Optional.empty();
        }
        LocalDateTime activationUtc = configuredActivation.get();

        int preparationMinutes = preparationMinutes(profile);
        int priorityLeadMinutes = priorityLeadMinutes(profile);
        boolean prioritySlot = prioritySlotEnabled(profile);

        var window = BearTrapHelper.calculateWindow(
                activationUtc.toInstant(ZoneOffset.UTC),
                preparationMinutes,
                TRAP_DURATION_MINUTES,
                2,
                clock);

        Instant now = clock.instant();
        Instant preparationStart = window.getState() == WindowState.INSIDE
                ? window.getCurrentWindowStart()
                : window.getNextWindowStart();
        if (BearTrapTurns.enabled(profile)) {
            Instant activation = preparationStart.plus(preparationMinutes, ChronoUnit.MINUTES);
            priorityLeadMinutes = Math.max(priorityLeadMinutes,
                    BearTrapTurns.fleetLeadMinutes(activation, clock) - preparationMinutes);
        }
        Instant arrivalStart = prioritySlot
                ? preparationStart.minus(priorityLeadMinutes, ChronoUnit.MINUTES)
                : preparationStart;

        Instant nextRunInstant;
        if (window.getState() == WindowState.INSIDE || !arrivalStart.isAfter(now)) {
            nextRunInstant = now;
        } else {
            nextRunInstant = arrivalStart;
        }

        Instant boostUntil = window.getState() == WindowState.INSIDE
                ? window.getCurrentWindowEnd()
                : preparationStart.plus(preparationMinutes + TRAP_DURATION_MINUTES, ChronoUnit.MINUTES);
        boolean urgentForSlot = prioritySlot
                && !now.isBefore(arrivalStart)
                && now.isBefore(boostUntil);

        return Optional.of(new Plan(
                trapNumber,
                scheduleKey,
                activationUtc,
                preparationMinutes,
                priorityLeadMinutes,
                prioritySlot,
                urgentForSlot,
                arrivalStart,
                LocalDateTime.ofInstant(nextRunInstant, queueZone)));
    }

    /** Taking turns needs the same early arrival and slot priority as the explicit priority slot. */
    public static boolean prioritySlotEnabled(AccountDescriptor profile) {
        return profile != null && (Boolean.TRUE.equals(
                profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, Boolean.class))
                || BearTrapTurns.enabled(profile));
    }

    /** Start of the running trap, or of the next one. */
    static Optional<Instant> activation(AccountDescriptor profile, Clock clock) {
        if (profile == null) {
            return Optional.empty();
        }
        Optional<BearTrapPlanner.Occurrence> chosen = BearTrapChoices.chosen(profile, clock);
        if (chosen.isPresent()) {
            return Optional.of(chosen.get().start());
        }
        int preparationMinutes = preparationMinutes(profile);
        return configuredActivation(profile, scheduleKey(selectedTrapNumber(profile))).map(anchor -> {
            var window = BearTrapHelper.calculateWindow(anchor.toInstant(ZoneOffset.UTC),
                    preparationMinutes, TRAP_DURATION_MINUTES, 2, clock);
            Instant preparation = window.getState() == WindowState.INSIDE
                    ? window.getCurrentWindowStart()
                    : window.getNextWindowStart();
            return preparation.plus(preparationMinutes, ChronoUnit.MINUTES);
        });
    }

    static Instant endOf(Instant activation) {
        return activation.plus(TRAP_DURATION_MINUTES, ChronoUnit.MINUTES);
    }

    /** The event this account should be claiming the emulator for right now. */
    static Optional<BearTrapTurnOrder.Event> turnEvent(AccountDescriptor profile, Clock clock) {
        return resolve(profile, clock, ZoneId.systemDefault())
                .filter(Plan::urgentForSlot)
                .map(plan -> {
                    var window = BearTrapHelper.calculateWindow(
                            plan.activationUtc().toInstant(ZoneOffset.UTC),
                            plan.preparationMinutes(), TRAP_DURATION_MINUTES, 2, clock);
                    Instant preparation = window.getState() == WindowState.INSIDE
                            ? window.getCurrentWindowStart()
                            : window.getNextWindowStart();
                    Instant activation = preparation.plus(plan.preparationMinutes(), ChronoUnit.MINUTES);
                    return new BearTrapTurnOrder.Event(preparation, activation,
                            activation.plus(TRAP_DURATION_MINUTES, ChronoUnit.MINUTES));
                });
    }

    public static int preparationMinutes(AccountDescriptor profile) {
        Integer configured = profile == null
                ? null
                : profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_PREPARATION_TIME_INT, Integer.class);
        if (configured == null || configured < 0) {
            return DEFAULT_PREPARATION_MINUTES;
        }
        return configured;
    }

    public static int priorityLeadMinutes(AccountDescriptor profile) {
        if (!prioritySlotEnabled(profile)) {
            return 0;
        }
        Integer configured = profile.getConfig(
                ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, Integer.class);
        if (configured == null || configured < 0) {
            return DEFAULT_PRIORITY_LEAD_MINUTES;
        }
        return Math.min(configured, MAX_PRIORITY_LEAD_MINUTES);
    }

    public static int taskPriority(AccountDescriptor profile) {
        return taskPriority(profile, Clock.systemUTC(), ZoneId.systemDefault());
    }

    static int taskPriority(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (!prioritySlotEnabled(profile)) {
            return 900;
        }
        return resolve(profile, clock, queueZone)
                .filter(Plan::urgentForSlot)
                .map(plan -> URGENT_TASK_PRIORITY)
                .orElse(900);
    }

    /**
     * True while this account is arriving for the trap or playing it. Those
     * startups skip staggered boot so the shared slots can fill in parallel.
     */
    public static boolean inParticipationWindow(AccountDescriptor profile) {
        return inParticipationWindow(profile, Clock.systemUTC());
    }

    static boolean inParticipationWindow(AccountDescriptor profile, Clock clock) {
        if (profile == null
                || !Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, Boolean.class))) {
            return false;
        }
        return resolve(profile, clock, ZoneId.systemDefault()).map(plan -> {
            Instant now = clock.instant();
            Instant end = endOf(plan.activationUtc().toInstant(ZoneOffset.UTC));
            return !now.isBefore(plan.arrival()) && now.isBefore(end);
        }).orElse(false);
    }

    /** True when this profile should take the emulator from a same-emulator sibling. */
    public static boolean shouldClaimEmulatorNow(AccountDescriptor profile) {
        return shouldClaimEmulatorNow(profile, Clock.systemUTC());
    }

    static boolean shouldClaimEmulatorNow(AccountDescriptor profile, Clock clock) {
        if (BearTrapTurns.enabled(profile)) {
            return BearTrapTurns.holdsTurn(profile);
        }
        return shouldClaimEmulatorNow(profile, clock, ZoneId.systemDefault());
    }

    static boolean shouldClaimEmulatorNow(AccountDescriptor profile, Clock clock, ZoneId queueZone) {
        if (!prioritySlotEnabled(profile)) {
            return false;
        }
        if (!Boolean.TRUE.equals(profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, Boolean.class))) {
            return false;
        }
        return resolve(profile, clock, queueZone).map(Plan::urgentForSlot).orElse(false);
    }

    public static ConfigurationKeyEnum scheduleKey(int trapNumber) {
        return trapNumber == 2
                ? ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING
                : ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING;
    }

    static int selectedTrapNumber(AccountDescriptor profile) {
        Integer configured = profile.getConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, Integer.class);
        return configured != null && configured == 2 ? 2 : DEFAULT_TRAP_NUMBER;
    }

    static Optional<LocalDateTime> configuredActivation(
            AccountDescriptor profile,
            ConfigurationKeyEnum scheduleKey) {
        return profile.getConfigs().stream()
                .filter(config -> scheduleKey.equals(config.getSettingKey())
                        || scheduleKey.name().equalsIgnoreCase(String.valueOf(config.getSettingKey())))
                .map(config -> config.getRawValue())
                .filter(value -> value != null && !value.isBlank())
                .findFirst()
                .flatMap(BearTrapParticipationSchedule::parseActivation);
    }

    private static Optional<LocalDateTime> parseActivation(String value) {
        try {
            return Optional.of(LocalDateTime.parse(value, CONFIG_DATE_TIME));
        } catch (DateTimeParseException ignored) {
            return Optional.empty();
        }
    }

    public record Plan(
            int trapNumber,
            ConfigurationKeyEnum scheduleKey,
            LocalDateTime activationUtc,
            int preparationMinutes,
            int priorityLeadMinutes,
            boolean prioritySlot,
            boolean urgentForSlot,
            Instant arrival,
            LocalDateTime nextRun) {
    }
}
