package dev.frostguard.app.panel.profile;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;

class TaskSettingLabelCatalogTest {

    @Test
    void humanizeStripsTaskSuffixes() {
        assertEquals("Arena Activation Time",
                TaskSettingLabelCatalog.humanize("ARENA_TASK_ACTIVATION_TIME_STRING"));
        assertEquals("Arena",
                TaskSettingLabelCatalog.humanize("ARENA_TASK_BOOL"));
        assertEquals("Arena Extra Attempts",
                TaskSettingLabelCatalog.humanize("ARENA_TASK_EXTRA_ATTEMPTS_INT"));
    }

    @Test
    void putIfBetterKeepsRicherLabel() {
        TaskSettingLabelCatalog catalog = new TaskSettingLabelCatalog();
        catalog.putIfBetter(new TaskSettingLabelCatalog.SettingUi(
                ConfigurationKeyEnum.ARENA_TASK_BOOL,
                "Arena",
                TaskSettingLabelCatalog.EditorKind.CHECKBOX,
                List.of()));
        catalog.putIfBetter(new TaskSettingLabelCatalog.SettingUi(
                ConfigurationKeyEnum.ARENA_TASK_BOOL,
                "Enable arena",
                TaskSettingLabelCatalog.EditorKind.CHECKBOX,
                List.of()));
        assertEquals("Enable arena", catalog.labelFor(ConfigurationKeyEnum.ARENA_TASK_BOOL));
    }
}
