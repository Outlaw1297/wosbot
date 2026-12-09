package dev.frostguard.app.panel.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Map;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;

class ProfileTemplateSupportTest {

    @Test
    void extractsOnlyEligibleConfigs() {
        ProfileAux profile = new ProfileAux(1L, "Farm", "0", true, 50L, "IDLE", 30L,
                null, null, null, null);
        profile.getConfigs().add(new ConfigAux(ConfigurationKeyEnum.INTEL_BOOL.name(), "true"));
        profile.getConfigs().add(new ConfigAux(ConfigurationKeyEnum.STATISTICS_JSON_STRING.name(), "{}"));

        Map<ConfigurationKeyEnum, String> values = ProfileTemplateSupport.eligibleConfigsFrom(profile);
        assertEquals("true", values.get(ConfigurationKeyEnum.INTEL_BOOL));
        assertFalse(values.containsKey(ConfigurationKeyEnum.STATISTICS_JSON_STRING));
        assertTrue(values.size() == 1);
    }
}
