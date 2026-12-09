package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.configs.ConfigTemplateDocument;
import dev.frostguard.api.configs.ConfigurationKeyEnum;

class ConfigTemplateStoreTest {

    @TempDir
    Path workspace;

    @Test
    void savesLoadsAndRemovesProgramTemplate() throws Exception {
        ConfigTemplateStore store = new ConfigTemplateStore(
                ConfigTemplateDocument.Kind.program, workspace.resolve("program-templates"));

        Map<ConfigurationKeyEnum, String> values = new LinkedHashMap<>();
        values.put(ConfigurationKeyEnum.INTEL_BOOL, "true");
        values.put(ConfigurationKeyEnum.STATISTICS_JSON_STRING, "{}");

        ConfigTemplateDocument saved = store.save(
                new ConfigTemplateDocument(ConfigTemplateDocument.Kind.program, "SVS", true, values),
                false);

        assertEquals("SVS", saved.getName());
        assertTrue(saved.getProfileEnabled());
        assertTrue(saved.eligibleConfigMap().containsKey(ConfigurationKeyEnum.INTEL_BOOL));
        assertFalse(saved.eligibleConfigMap().containsKey(ConfigurationKeyEnum.STATISTICS_JSON_STRING));

        ConfigTemplateDocument loaded = store.findByName("SVS").orElseThrow();
        assertEquals("true", loaded.eligibleConfigMap().get(ConfigurationKeyEnum.INTEL_BOOL));
        assertEquals(1, store.list().size());
        assertTrue(store.remove("SVS"));
        assertTrue(store.list().isEmpty());
    }

    @Test
    void rejectsProgramTemplateWithoutEnabledFlag() {
        ConfigTemplateStore store = new ConfigTemplateStore(
                ConfigTemplateDocument.Kind.program, workspace.resolve("program-templates"));
        ConfigTemplateDocument document = new ConfigTemplateDocument(
                ConfigTemplateDocument.Kind.program, "Bad", null, Map.of());
        assertThrows(Exception.class, () -> store.save(document, false));
    }

    @Test
    void taskTemplateOmitsEnabledAndFiltersUnknownRuntime() throws Exception {
        ConfigTemplateStore store = new ConfigTemplateStore(
                ConfigTemplateDocument.Kind.task, workspace.resolve("task-templates"));
        Map<ConfigurationKeyEnum, String> values = Map.of(
                ConfigurationKeyEnum.ALLIANCE_TECH_BOOL, "true",
                ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING, "x");
        ConfigTemplateDocument saved = store.save(
                new ConfigTemplateDocument(ConfigTemplateDocument.Kind.task, "Farm", null, values),
                false);
        assertTrue(saved.eligibleConfigMap().containsKey(ConfigurationKeyEnum.ALLIANCE_TECH_BOOL));
        assertFalse(saved.eligibleConfigMap().containsKey(ConfigurationKeyEnum.GATHER_LAST_RECALL_TIME_STRING));
    }
}
