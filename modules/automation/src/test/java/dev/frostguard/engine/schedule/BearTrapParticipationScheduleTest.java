package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class BearTrapParticipationScheduleTest {

    @Test
    void selectedTrapTwoUsesTimerTwoRegardlessOfProtectionSwitches() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, 2);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PREPARATION_TIME_INT, 10);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_1_ENABLED_BOOL, false);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_ENABLED_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING, "28-07-2026 01:00");
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, "29-07-2026 19:00");

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                Clock.fixed(Instant.parse("2026-07-28T12:00:00Z"), ZoneId.of("UTC")),
                ZoneId.of("Europe/London")).orElseThrow();

        assertEquals(2, plan.trapNumber());
        assertEquals(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, plan.scheduleKey());
        assertEquals(LocalDateTime.of(2026, 7, 29, 19, 50), plan.nextRun());
        assertFalse(plan.prioritySlot());
        assertFalse(plan.urgentForSlot());
    }

    @Test
    void activeSelectedWindowRunsImmediately() {
        AccountDescriptor profile = profileWithTrapTwo();
        Clock insideWindow = Clock.fixed(
                Instant.parse("2026-07-29T18:55:00Z"),
                ZoneId.of("UTC"));

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                insideWindow,
                ZoneId.of("UTC")).orElseThrow();

        assertEquals(LocalDateTime.of(2026, 7, 29, 18, 55), plan.nextRun());
    }

    @Test
    void expiredSelectedWindowUsesItsNextFortyEightHourPreparationStart() {
        AccountDescriptor profile = profileWithTrapTwo();
        Clock afterWindow = Clock.fixed(
                Instant.parse("2026-07-30T00:00:00Z"),
                ZoneId.of("UTC"));

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                afterWindow,
                ZoneId.of("UTC")).orElseThrow();

        assertEquals(LocalDateTime.of(2026, 7, 31, 18, 50), plan.nextRun());
    }

    @Test
    void incompleteSelectedTimerDoesNotReplaceAPersistedSchedule() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, 2);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING, "28-07-2026 01:00");

        assertTrue(BearTrapParticipationSchedule.resolve(
                profile,
                Clock.systemUTC(),
                ZoneId.of("UTC")).isEmpty());
    }

    @Test
    void prioritySlotPullsArrivalBeforePreparationForInitializeAndRecall() {
        AccountDescriptor profile = profileWithTrapTwo();
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, 8);

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                Clock.fixed(Instant.parse("2026-07-28T12:00:00Z"), ZoneId.of("UTC")),
                ZoneId.of("UTC")).orElseThrow();

        // Preparation opens 18:50 UTC; priority lead starts 8 minutes earlier.
        assertEquals(LocalDateTime.of(2026, 7, 29, 18, 42), plan.nextRun());
        assertTrue(plan.prioritySlot());
        assertFalse(plan.urgentForSlot());
        assertEquals(8, plan.priorityLeadMinutes());
        assertFalse(BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile));
    }

    @Test
    void prioritySlotBecomesUrgentAtArrivalAndBoostsSlotQueue() {
        AccountDescriptor profile = profileWithTrapTwo();
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, 8);

        Clock atArrival = Clock.fixed(
                Instant.parse("2026-07-29T18:42:00Z"),
                ZoneId.of("UTC"));

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                atArrival,
                ZoneId.of("UTC")).orElseThrow();

        assertEquals(LocalDateTime.of(2026, 7, 29, 18, 42), plan.nextRun());
        assertTrue(plan.urgentForSlot());
        assertEquals(BearTrapParticipationSchedule.URGENT_TASK_PRIORITY,
                BearTrapParticipationSchedule.taskPriority(profile, atArrival, ZoneId.of("UTC")));
        assertTrue(BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile, atArrival, ZoneId.of("UTC")));
    }

    @Test
    void priorityDisabledKeepsNormalPreparationArrival() {
        AccountDescriptor profile = profileWithTrapTwo();
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, false);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, 20);

        BearTrapParticipationSchedule.Plan plan = BearTrapParticipationSchedule.resolve(
                profile,
                Clock.fixed(Instant.parse("2026-07-28T12:00:00Z"), ZoneId.of("UTC")),
                ZoneId.of("UTC")).orElseThrow();

        assertEquals(LocalDateTime.of(2026, 7, 29, 18, 50), plan.nextRun());
        assertEquals(0, plan.priorityLeadMinutes());
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        assertFalse(BearTrapParticipationSchedule.shouldClaimEmulatorNow(profile,
                Clock.fixed(Instant.parse("2026-07-29T19:05:00Z"), ZoneId.of("UTC")), ZoneId.of("UTC")));
    }

    @Test
    void trapAccountsSkipStaggeredStartupFromArrivalThroughTheEnd() {
        AccountDescriptor profile = profileWithTrapTwo();
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_LEAD_MINUTES_INT, 8);

        Clock beforeArrival = Clock.fixed(Instant.parse("2026-07-29T18:41:00Z"), ZoneId.of("UTC"));
        Clock atArrival = Clock.fixed(Instant.parse("2026-07-29T18:42:00Z"), ZoneId.of("UTC"));
        Clock duringTrap = Clock.fixed(Instant.parse("2026-07-29T19:10:00Z"), ZoneId.of("UTC"));
        Clock afterEnd = Clock.fixed(Instant.parse("2026-07-29T19:31:00Z"), ZoneId.of("UTC"));

        assertFalse(BearTrapParticipationSchedule.inParticipationWindow(profile, beforeArrival));
        assertTrue(BearTrapParticipationSchedule.inParticipationWindow(profile, atArrival));
        assertTrue(BearTrapParticipationSchedule.inParticipationWindow(profile, duringTrap));
        assertFalse(BearTrapParticipationSchedule.inParticipationWindow(profile, afterEnd));
    }

    @Test
    void anAccountWithoutTheTrapEventKeepsStaggeredStartup() {
        AccountDescriptor profile = profileWithTrapTwo();
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_EVENT_BOOL, false);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PRIORITY_SLOT_BOOL, true);

        assertFalse(BearTrapParticipationSchedule.inParticipationWindow(profile,
                Clock.fixed(Instant.parse("2026-07-29T19:10:00Z"), ZoneId.of("UTC"))));
    }

    private static AccountDescriptor profileWithTrapTwo() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_NUMBER_INT, 2);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_PREPARATION_TIME_INT, 10);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING, "29-07-2026 19:00");
        return profile;
    }
}
