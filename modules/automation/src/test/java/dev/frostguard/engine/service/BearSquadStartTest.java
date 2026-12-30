package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class BearSquadStartTest {

    @Test
    void onlyASingleBuildIgnoresTheStoredDate() {
        AccountDescriptor account = new AccountDescriptor(1L, "Test", "1", true, 1L, 30L);
        assertTrue(ScheduleService.startsAfresh(account, TpDailyTaskEnum.BEAR_SQUADS));
        assertFalse(ScheduleService.startsAfresh(account, TpDailyTaskEnum.BEAR_TRAP));

        account.setConfig(ConfigurationKeyEnum.BEAR_SQUADS_REPEAT_BOOL, "true");
        assertFalse(ScheduleService.startsAfresh(account, TpDailyTaskEnum.BEAR_SQUADS));
    }
}
