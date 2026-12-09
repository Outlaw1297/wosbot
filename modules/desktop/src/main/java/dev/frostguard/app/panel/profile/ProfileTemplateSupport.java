package dev.frostguard.app.panel.profile;

import java.util.LinkedHashMap;
import java.util.Map;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.ProfileConfigTemplateKeys;

final class ProfileTemplateSupport {

    private ProfileTemplateSupport() {
    }

    static Map<ConfigurationKeyEnum, String> eligibleConfigsFrom(ProfileAux profile) {
        LinkedHashMap<ConfigurationKeyEnum, String> values = new LinkedHashMap<>();
        if (profile == null || profile.getConfigs() == null) {
            return values;
        }
        for (ConfigAux config : profile.getConfigs()) {
            if (config == null || config.getName() == null) {
                continue;
            }
            ConfigurationKeyEnum key = ConfigurationKeyEnum.fromName(config.getName());
            if (ProfileConfigTemplateKeys.isTemplateEligible(key)) {
                values.put(key, config.getValue() == null ? "" : config.getValue());
            }
        }
        return values;
    }

    static Map<ConfigurationKeyEnum, String> seedTaskSettings(ProfileAux profile,
            java.util.Set<ConfigurationKeyEnum> keys) {
        LinkedHashMap<ConfigurationKeyEnum, String> values = new LinkedHashMap<>();
        if (keys == null) {
            return values;
        }
        Map<ConfigurationKeyEnum, String> fromProfile = eligibleConfigsFrom(profile);
        for (ConfigurationKeyEnum key : keys) {
            if (key == null) {
                continue;
            }
            String value = fromProfile.get(key);
            values.put(key, value != null ? value : key.getDefaultValue());
        }
        return values;
    }
}
