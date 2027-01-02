package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class GatherSvsProtectionTest {

    private static final ZoneId UTC = ZoneOffset.UTC;
    private static final Clock INSIDE = Clock.fixed(Instant.parse("2027-01-01T12:00:00Z"), UTC);
    private static final Clock BEFORE = Clock.fixed(Instant.parse("2027-01-01T00:30:00Z"), UTC);

    @Test
    void holdsGatherOnlyInsideTheEnabledEventWindow() {
        AccountDescriptor profile = eventProfile();
        assertTrue(GatherSvsProtection.holding(profile, INSIDE, UTC));
        assertFalse(GatherSvsProtection.holding(profile, BEFORE, UTC));

        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL, false);
        assertFalse(GatherSvsProtection.holding(profile, INSIDE, UTC));
    }

    @Test
    void resumesAtTheWindowEnd() {
        assertEquals(
                LocalDateTime.of(2027, 1, 2, 0, 0),
                GatherSvsProtection.resumeAt(eventProfile(), INSIDE, UTC).orElseThrow());
    }

    @Test
    void wakesGatherUntilASkipHasAlreadyReachedTheWindowEnd() {
        AccountDescriptor profile = eventProfile();
        profile.setConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, true);
        LocalDateTime laterToday = LocalDateTime.of(2027, 1, 1, 18, 0);
        LocalDateTime windowEnd = LocalDateTime.of(2027, 1, 2, 0, 0);

        assertTrue(GatherSvsProtection.shouldWakeGather(profile, laterToday, INSIDE, UTC));
        assertFalse(GatherSvsProtection.shouldWakeGather(profile, windowEnd, INSIDE, UTC));

        profile.setConfig(ConfigurationKeyEnum.GATHER_TASK_BOOL, false);
        assertFalse(GatherSvsProtection.shouldWakeGather(profile, laterToday, INSIDE, UTC));
    }

    private static AccountDescriptor eventProfile() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_BOOL, true);
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING, "01-01-2027 01:00");
        profile.setConfig(ConfigurationKeyEnum.CITY_SHIELD_EVENT_COOLDOWN_DAYS_INT, 28);
        return profile;
    }
}
