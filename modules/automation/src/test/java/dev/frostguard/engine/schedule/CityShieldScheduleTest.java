package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.engine.service.CityShieldService;

class CityShieldScheduleTest {

    private static final ZoneId UTC = ZoneId.of("UTC");

    @Test
    void maintainSchedulesEntryIntoConfiguredLeadWindow() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 7, 12, 0, 0);
        assertEquals(
                LocalDateTime.of(2026, 12, 7, 13, 0, 0),
                CityShieldSchedule.maintainNextCheck(now, Duration.ofHours(2)));
        assertEquals(
                LocalDateTime.of(2026, 12, 7, 13, 15, 0),
                CityShieldSchedule.maintainNextCheck(
                        now, Duration.ofHours(2), Duration.ofMinutes(45)));
    }

    @Test
    void maintainInsideReapplyWindowRunsNow() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 7, 12, 0, 0);
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, Duration.ofMinutes(60)));
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, Duration.ofMinutes(25)));
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, Duration.ofMinutes(5)));
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, Duration.ofMinutes(3)));
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, Duration.ZERO));
        assertEquals(now, CityShieldSchedule.maintainNextCheck(now, null));
    }

    @Test
    void shouldReapplyUsesProfileLeadMinutes() {
        assertTrue(CityShieldSchedule.shouldReapply(null));
        assertTrue(CityShieldSchedule.shouldReapply(Duration.ZERO));
        assertTrue(CityShieldSchedule.shouldReapply(Duration.ofMinutes(60)));
        assertFalse(CityShieldSchedule.shouldReapply(Duration.ofMinutes(61)));
        assertTrue(CityShieldSchedule.shouldReapply(Duration.ofMinutes(45), Duration.ofMinutes(45)));
        assertFalse(CityShieldSchedule.shouldReapply(Duration.ofMinutes(46), Duration.ofMinutes(45)));

        AccountDescriptor profile = new AccountDescriptor(7L);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_REAPPLY_MINUTES_INT, 90);
        assertEquals(90, CityShieldSchedule.reapplyMinutes(profile));
        assertTrue(CityShieldSchedule.shouldReapply(Duration.ofMinutes(90), profile));
        assertFalse(CityShieldSchedule.shouldReapply(Duration.ofMinutes(91), profile));
        assertTrue(CityShieldSchedule.isCritical(Duration.ofMinutes(15)));
        assertFalse(CityShieldSchedule.isCritical(Duration.ofMinutes(16)));
    }

    @Test
    void eventKeepsCoverUntilTheReapplyLeadOpens() {
        AccountDescriptor profile = new AccountDescriptor(9L);
        Duration untilMidnight = Duration.ofHours(12);

        assertTrue(CityShieldSchedule.alreadyCovered(Duration.ofHours(7), untilMidnight, profile));
        assertTrue(CityShieldSchedule.alreadyCovered(Duration.ofHours(13), untilMidnight, profile));
        assertFalse(CityShieldSchedule.alreadyCovered(Duration.ofMinutes(45), untilMidnight, profile));
        assertFalse(CityShieldSchedule.alreadyCovered(Duration.ZERO, untilMidnight, profile));
        assertFalse(CityShieldSchedule.alreadyCovered(null, untilMidnight, profile));
        assertTrue(CityShieldSchedule.alreadyCovered(Duration.ofHours(2), null, profile));
        assertFalse(CityShieldSchedule.alreadyCovered(Duration.ofMinutes(30), null, profile));
    }

    @Test
    void urgentSlotUsesTrackedRemaining() {
        Clock clock = Clock.fixed(Instant.parse("2026-12-07T12:00:00Z"), UTC);
        CityShieldService.resetForTests(clock);
        AccountDescriptor profile = new AccountDescriptor(42L);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_MAINTAIN_BOOL, true);

        assertTrue(CityShieldSchedule.urgentForSlot(profile, false, Duration.ZERO, clock));
        assertFalse(CityShieldSchedule.urgentForSlot(profile, true, Duration.ZERO, clock),
                "maintain does not make the event task urgent");

        CityShieldService.getServices().recordActive(42L, Duration.ofHours(2));
        assertFalse(CityShieldSchedule.urgentForSlot(profile, false, Duration.ZERO, clock));

        CityShieldService.getServices().recordActive(42L, Duration.ofMinutes(20));
        assertTrue(CityShieldSchedule.urgentForSlot(profile, false, Duration.ZERO, clock));
    }

    @Test
    void windowEndsAtNextUtcMidnight() {
        assertEquals(
                LocalDateTime.of(2026, 12, 11, 0, 0),
                CityShieldSchedule.windowEndUtc(LocalDateTime.of(2026, 12, 10, 15, 30)));
        assertEquals(
                LocalDateTime.of(2026, 12, 11, 0, 0),
                CityShieldSchedule.windowEndUtc(LocalDateTime.of(2026, 12, 10, 0, 0)));
    }

    @Test
    void beforeWindowSchedulesAtConfiguredStart() {
        CityShieldSchedule.EventPlan plan = CityShieldSchedule.resolveEventWindow(
                LocalDateTime.of(2026, 12, 10, 15, 0),
                28,
                Clock.fixed(Instant.parse("2026-12-09T12:00:00Z"), UTC),
                UTC);

        assertFalse(plan.insideWindow());
        assertEquals(LocalDateTime.of(2026, 12, 10, 15, 0), plan.startUtc());
        assertEquals(LocalDateTime.of(2026, 12, 11, 0, 0), plan.endUtc());
        assertEquals(LocalDateTime.of(2026, 12, 10, 15, 0), plan.nextRun());
    }

    @Test
    void insideWindowRunsImmediatelyUntilMidnight() {
        CityShieldSchedule.EventPlan plan = CityShieldSchedule.resolveEventWindow(
                LocalDateTime.of(2026, 12, 10, 15, 0),
                28,
                Clock.fixed(Instant.parse("2026-12-10T18:00:00Z"), UTC),
                UTC);

        assertTrue(plan.insideWindow());
        assertEquals(LocalDateTime.of(2026, 12, 10, 18, 0), plan.nextRun());
        assertEquals(LocalDateTime.of(2026, 12, 11, 0, 0), plan.endUtc());
    }

    @Test
    void afterWindowAdvancesByCooldownDays() {
        CityShieldSchedule.EventPlan plan = CityShieldSchedule.resolveEventWindow(
                LocalDateTime.of(2026, 12, 10, 15, 0),
                28,
                Clock.fixed(Instant.parse("2026-12-11T00:00:00Z"), UTC),
                UTC);

        assertFalse(plan.insideWindow());
        assertEquals(LocalDateTime.of(2027, 1, 7, 15, 0), plan.startUtc());
        assertEquals(LocalDateTime.of(2027, 1, 8, 0, 0), plan.endUtc());
        assertEquals(LocalDateTime.of(2027, 1, 7, 15, 0), plan.nextRun());
    }

    @Test
    void buyWithGemsDefaultsTrueAndHonorsConfig() {
        AccountDescriptor defaults = new AccountDescriptor(3L);
        assertTrue(CityShieldSchedule.buyWithGems(defaults));
        assertTrue(CityShieldSchedule.buyWithGems(null));

        AccountDescriptor disabled = new AccountDescriptor(4L);
        disabled.setConfig(ConfigurationKeyEnum.CITY_SHIELD_BUY_WITH_GEMS_BOOL, false);
        assertFalse(CityShieldSchedule.buyWithGems(disabled));
    }

    @Test
    void incompleteEventStartProducesNoPlan() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL, true);

        assertTrue(CityShieldSchedule.resolveEvent(
                profile,
                Clock.systemUTC(),
                UTC).isEmpty());
    }

    @Test
    void completeEventStartUsesConfiguredCooldown() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING, "10-12-2026 15:00");
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_COOLDOWN_DAYS_INT, 14);

        CityShieldSchedule.EventPlan plan = CityShieldSchedule.resolveEvent(
                profile,
                Clock.fixed(Instant.parse("2026-12-11T01:00:00Z"), UTC),
                UTC).orElseThrow();

        assertEquals(LocalDateTime.of(2026, 12, 24, 15, 0), plan.startUtc());
        assertEquals(14, plan.cooldownDays());
    }
}
