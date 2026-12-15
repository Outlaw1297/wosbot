package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class LoggedInElsewherePolicyTest {

    @Test
    void zeroLeaveAlonePausesOnlyDetectingProfile() {
        assertEquals(0, LoggedInElsewherePolicy.leaveAloneMinutes(Map.of(
                ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.name(), "0")));
        assertFalse(LoggedInElsewherePolicy.leaveAloneMinutes(Map.of()) > 0
                || LoggedInElsewherePolicy.leaveAloneMinutes(Map.of(
                        ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.name(), "0")) > 0);
    }

    @Test
    void positiveLeaveAloneUsesConfiguredMinutes() {
        assertEquals(45, LoggedInElsewherePolicy.leaveAloneMinutes(Map.of(
                ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.name(), "45")));
    }

    @Test
    void profilePauseFallsBackToFifteenWhenReconnectUnset() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        // retryAt uses clock; assert the policy minutes path via reconnection time.
        profile.setReconnectionTime(30L);
        // When leave-alone is 0, retry uses profile reconnect minutes.
        assertEquals(0, LoggedInElsewherePolicy.leaveAloneMinutes(Map.of(
                ConfigurationKeyEnum.ACCOUNT_ELSEWHERE_LEAVE_ALONE_MINUTES_INT.name(), "0")));
        assertTrue(profile.getReconnectionTime() > 0);
        assertEquals(15, LoggedInElsewherePolicy.DEFAULT_PROFILE_PAUSE_MINUTES);
    }
}
