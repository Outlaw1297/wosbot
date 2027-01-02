package dev.frostguard.api.configs;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ProfileConfigTemplateKeysTest {

    @Test
    void includesTaskEnableAndFeatureKeys() {
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.INTEL_BOOL));
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.ALLIANCE_TECH_BOOL));
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.ALLIANCE_TECH_OFFSET_INT));
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(
                ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING));
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(
                ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING));
        assertTrue(ProfileConfigTemplateKeys.isTemplateEligible(
                ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING));
    }

    @Test
    void excludesSystemAnalyticsAndRuntimeState() {
        assertFalse(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.MAX_RUNNING_EMULATORS_INT));
        assertFalse(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.STATISTICS_JSON_STRING));
        assertFalse(ProfileConfigTemplateKeys.isTemplateEligible(
                ConfigurationKeyEnum.CITY_UPGRADE_CONSTRUCTION_LOCK_STRING));
        assertFalse(ProfileConfigTemplateKeys.isTemplateEligible(ConfigurationKeyEnum.GIFT_CODE_STATE_JSON));
        assertFalse(ProfileConfigTemplateKeys.isTemplateEligible(
                ConfigurationKeyEnum.VIP_NEXT_MONTHLY_BUY_TIME_STRING));
    }

    @Test
    void forTaskIncludesEnableAndStemRelatedKeys() {
        assertTrue(ProfileConfigTemplateKeys.forTask(TpDailyTaskEnum.INTEL).contains(ConfigurationKeyEnum.INTEL_BOOL));
    }
}
