package dev.frostguard.api.configs;

import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Allowlist of profile task/feature keys that Program templates, Task templates,
 * and bulk task edit may copy. Identity fields and runtime/progress state are excluded.
 */
public final class ProfileConfigTemplateKeys {

    private static final Set<ConfigurationKeyEnum.ConfigCategory> TEMPLATE_CATEGORIES = EnumSet.of(
            ConfigurationKeyEnum.ConfigCategory.ALLIANCE,
            ConfigurationKeyEnum.ConfigCategory.CITY,
            ConfigurationKeyEnum.ConfigCategory.DAILIES,
            ConfigurationKeyEnum.ConfigCategory.EVENTS,
            ConfigurationKeyEnum.ConfigCategory.EXPERTS,
            ConfigurationKeyEnum.ConfigCategory.GATHERING,
            ConfigurationKeyEnum.ConfigCategory.INTEL,
            ConfigurationKeyEnum.ConfigCategory.PETS,
            ConfigurationKeyEnum.ConfigCategory.SHOPS,
            ConfigurationKeyEnum.ConfigCategory.TESTING,
            ConfigurationKeyEnum.ConfigCategory.TRAINING);

    private static final Set<ConfigurationKeyEnum> EXPLICIT_INCLUSIONS = EnumSet.of(
            ConfigurationKeyEnum.CITY_SHIELD_EVENT_START_DATETIME_STRING,
            // These are operator-set 48-hour anchors, not runtime progress.
            ConfigurationKeyEnum.BEAR_TRAP_SCHEDULE_DATETIME_STRING,
            ConfigurationKeyEnum.BEAR_TRAP_TIMER_2_SCHEDULE_DATETIME_STRING);

    private static final Set<ConfigurationKeyEnum> EXPLICIT_EXCLUSIONS = EnumSet.of(
            ConfigurationKeyEnum.STATISTICS_JSON_STRING,
            ConfigurationKeyEnum.CITY_UPGRADE_CONSTRUCTION_LOCK_STRING,
            ConfigurationKeyEnum.STOREHOUSE_STAMINA_CLAIM_TIME_STRING,
            ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING,
            ConfigurationKeyEnum.LIFE_ESSENCE_CONSECUTIVE_FAILURES_INT,
            ConfigurationKeyEnum.PET_SKILL_GATHERING_LAST_DEPLOYED_AT_STRING,
            ConfigurationKeyEnum.GIFT_CODE_STATE_JSON,
            ConfigurationKeyEnum.VIP_NEXT_MONTHLY_BUY_TIME_STRING);

    private static final Set<ConfigurationKeyEnum> ALLOWED;

    static {
        EnumSet<ConfigurationKeyEnum> allowed = EnumSet.noneOf(ConfigurationKeyEnum.class);
        for (ConfigurationKeyEnum key : ConfigurationKeyEnum.values()) {
            if (isEligible(key)) {
                allowed.add(key);
            }
        }
        for (TpDailyTaskEnum task : TpDailyTaskEnum.values()) {
            ConfigurationKeyEnum enable = task.getConfigKey();
            if (enable != null && !enable.isLegacyOnly()) {
                allowed.add(enable);
            }
        }
        ALLOWED = Collections.unmodifiableSet(allowed);
    }

    private ProfileConfigTemplateKeys() {
    }

    public static boolean isTemplateEligible(ConfigurationKeyEnum key) {
        return key != null && ALLOWED.contains(key);
    }

    public static Set<ConfigurationKeyEnum> allEligible() {
        return ALLOWED;
    }

    /**
     * Keys that belong to one official task for bulk task edit: the enable switch
     * plus allowlisted keys sharing the enable key's name stem.
     */
    public static Set<ConfigurationKeyEnum> forTask(TpDailyTaskEnum task) {
        if (task == null || task.getConfigKey() == null) {
            return Set.of();
        }
        ConfigurationKeyEnum enable = task.getConfigKey();
        String stem = stemOf(enable.name());
        EnumSet<ConfigurationKeyEnum> keys = EnumSet.of(enable);
        for (ConfigurationKeyEnum key : ALLOWED) {
            if (key.name().startsWith(stem)) {
                keys.add(key);
            }
        }
        return Collections.unmodifiableSet(keys);
    }

    /** Filters a raw name→value map to eligible keys only. */
    public static Map<ConfigurationKeyEnum, String> filter(Map<String, String> raw) {
        LinkedHashMap<ConfigurationKeyEnum, String> filtered = new LinkedHashMap<>();
        if (raw == null) {
            return filtered;
        }
        for (Map.Entry<String, String> entry : raw.entrySet()) {
            ConfigurationKeyEnum key = ConfigurationKeyEnum.fromName(entry.getKey());
            if (isTemplateEligible(key)) {
                filtered.put(key, entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return filtered;
    }

    public static Map<ConfigurationKeyEnum, String> filterKeys(Map<ConfigurationKeyEnum, String> raw) {
        LinkedHashMap<ConfigurationKeyEnum, String> filtered = new LinkedHashMap<>();
        if (raw == null) {
            return filtered;
        }
        for (Map.Entry<ConfigurationKeyEnum, String> entry : raw.entrySet()) {
            if (isTemplateEligible(entry.getKey())) {
                filtered.put(entry.getKey(), entry.getValue() == null ? "" : entry.getValue());
            }
        }
        return filtered;
    }

    static boolean isEligible(ConfigurationKeyEnum key) {
        if (key == null || key.isLegacyOnly()) {
            return false;
        }
        if (EXPLICIT_INCLUSIONS.contains(key)) {
            return true;
        }
        if (EXPLICIT_EXCLUSIONS.contains(key)) {
            return false;
        }
        if (!TEMPLATE_CATEGORIES.contains(key.category())) {
            return false;
        }
        return !looksLikeRuntimeState(key.name());
    }

    private static boolean looksLikeRuntimeState(String name) {
        String upper = name.toUpperCase(Locale.ROOT);
        return upper.endsWith("_DATETIME_STRING")
                || upper.endsWith("_LOCK_STRING")
                || upper.contains("CLAIM_TIME")
                || upper.contains("_LAST_")
                || upper.endsWith("_STATE_JSON")
                || upper.contains("STATISTICS_JSON")
                || upper.contains("CONSECUTIVE_FAILURES")
                || upper.contains("NEXT_SCROLL_TIME")
                || upper.contains("OBSERVE_ONLY");
    }

    private static String stemOf(String keyName) {
        Objects.requireNonNull(keyName, "keyName");
        if (keyName.endsWith("_BOOL")) {
            return keyName.substring(0, keyName.length() - "_BOOL".length()) + "_";
        }
        if (keyName.endsWith("_ENABLED_BOOL")) {
            return keyName.substring(0, keyName.length() - "_ENABLED_BOOL".length()) + "_";
        }
        int last = keyName.lastIndexOf('_');
        return last > 0 ? keyName.substring(0, last + 1) : keyName + "_";
    }
}
