package dev.frostguard.api.configs;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Versioned JSON document for Program and Task templates stored under the workspace.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ConfigTemplateDocument {

    public static final int FORMAT_VERSION = 1;

    public enum Kind {
        program,
        task
    }

    private int formatVersion = FORMAT_VERSION;
    private Kind kind;
    private String name;
    private Boolean profileEnabled;
    private List<ConfigEntry> configs = new ArrayList<>();

    public ConfigTemplateDocument() {
    }

    public ConfigTemplateDocument(Kind kind, String name, Boolean profileEnabled,
            Map<ConfigurationKeyEnum, String> values) {
        this.kind = Objects.requireNonNull(kind, "kind");
        this.name = Objects.requireNonNull(name, "name").trim();
        this.profileEnabled = profileEnabled;
        this.configs = new ArrayList<>();
        if (values != null) {
            for (Map.Entry<ConfigurationKeyEnum, String> entry : values.entrySet()) {
                if (entry.getKey() == null) {
                    continue;
                }
                configs.add(new ConfigEntry(entry.getKey().name(),
                        entry.getValue() == null ? "" : entry.getValue()));
            }
        }
    }

    public int getFormatVersion() {
        return formatVersion;
    }

    public void setFormatVersion(int formatVersion) {
        this.formatVersion = formatVersion;
    }

    public Kind getKind() {
        return kind;
    }

    public void setKind(Kind kind) {
        this.kind = kind;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public Boolean getProfileEnabled() {
        return profileEnabled;
    }

    public void setProfileEnabled(Boolean profileEnabled) {
        this.profileEnabled = profileEnabled;
    }

    public List<ConfigEntry> getConfigs() {
        return configs;
    }

    public void setConfigs(List<ConfigEntry> configs) {
        this.configs = configs == null ? new ArrayList<>() : configs;
    }

    public Map<ConfigurationKeyEnum, String> eligibleConfigMap() {
        LinkedHashMap<String, String> raw = new LinkedHashMap<>();
        if (configs != null) {
            for (ConfigEntry entry : configs) {
                if (entry == null || entry.getName() == null) {
                    continue;
                }
                raw.put(entry.getName(), entry.getValue());
            }
        }
        return ProfileConfigTemplateKeys.filter(raw);
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public static final class ConfigEntry {
        private String name;
        private String value;

        public ConfigEntry() {
        }

        public ConfigEntry(String name, String value) {
            this.name = name;
            this.value = value;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getValue() {
            return value;
        }

        public void setValue(String value) {
            this.value = value;
        }
    }
}
