package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import org.junit.jupiter.api.Test;

class BootInjectionPolicyTest {

    @Test
    void initializeAndSkipTutorialRejectBackgroundInjections() {
        AccountDescriptor profile = new AccountDescriptor(1L);
        profile.setName("Test");
        profile.setEmulatorNumber("0");

        assertFalse(new InitializeRoutine(profile, TpDailyTaskEnum.INITIALIZE).acceptsInjections());
        assertFalse(new SkipTutorialRoutine(profile, TpDailyTaskEnum.SKIP_TUTORIAL).acceptsInjections());
    }
}
