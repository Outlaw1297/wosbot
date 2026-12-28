package dev.frostguard.api.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;

class AccountDescriptorSettingsTest {

    private static final ConfigurationKeyEnum STORED = ConfigurationKeyEnum.INTEL_BOOL;
    private static final ConfigurationKeyEnum ABSENT = ConfigurationKeyEnum.ACTIVE_HOURS_WEEKDAY_STRING;

    @Test
    void readingAnAbsentSettingDoesNotBreakAnIterationInProgress() {
        AccountDescriptor profile = profileWith(STORED, "true");
        profile.getConfigs().add(ConfigData.of(ConfigurationKeyEnum.ARENA_TASK_BOOL, "true", 1L));

        int visited = 0;
        for (ConfigData ignored : profile.getConfigs()) {
            profile.getConfig(ABSENT, String.class);
            visited++;
        }

        assertEquals(2, visited);
        assertEquals(3, profile.getConfigs().size());
    }

    @Test
    void readsAndWritesFromSeveralThreadsKeepEverySetting() throws Exception {
        List<ConfigurationKeyEnum> keys = Arrays.stream(ConfigurationKeyEnum.values())
                .filter(key -> key.name().endsWith("_STRING") && !key.isLegacyOnly())
                .toList();
        ExecutorService threads = Executors.newFixedThreadPool(4);
        try {
            for (int round = 0; round < 100; round++) {
                AccountDescriptor profile = new AccountDescriptor(1L);
                CountDownLatch start = new CountDownLatch(1);
                List<Future<?>> running = new ArrayList<>();
                for (int reader = 0; reader < 3; reader++) {
                    running.add(threads.submit(() -> {
                        start.await();
                        keys.forEach(key -> profile.getConfig(key, String.class));
                        return null;
                    }));
                }
                running.add(threads.submit(() -> {
                    start.await();
                    keys.forEach(key -> profile.setConfig(key, "written"));
                    return null;
                }));
                start.countDown();
                for (Future<?> task : running) {
                    task.get(30, TimeUnit.SECONDS);
                }

                assertEquals(keys.size(), profile.getConfigs().size(), "one entry per setting");
                for (ConfigData entry : profile.getConfigs()) {
                    assertEquals("written", entry.getRawValue(), entry.getConfigurationName());
                }
            }
        } finally {
            threads.shutdownNow();
        }
    }

    @Test
    void acceptsAnUnmodifiableSettingsList() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfigs(List.of(ConfigData.of(STORED, "true", 1L)));

        assertEquals(ABSENT.getDefaultValue(), profile.getConfig(ABSENT, String.class));
        assertEquals(true, profile.getConfig(STORED, Boolean.class));
    }

    private static AccountDescriptor profileWith(ConfigurationKeyEnum key, String value) {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setConfig(key, value);
        return profile;
    }
}
