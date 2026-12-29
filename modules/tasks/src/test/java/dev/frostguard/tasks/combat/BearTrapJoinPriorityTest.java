package dev.frostguard.tasks.combat;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

class BearTrapJoinPriorityTest {

    @Test
    void aSoleAccountJoinsWhenJoiningIsEnabled() {
        AccountDescriptor self = account(1L, "18", true, 10L, true, false);

        BearTrapJoinPriority.Decision decision = BearTrapJoinPriority.decide(self, List.of(self));

        assertTrue(decision.join());
        assertFalse(decision.sharedEmulator());
    }

    @Test
    void joiningStaysOffWhenTheCheckboxIsClear() {
        AccountDescriptor self = account(1L, "18", true, 10L, false, true);

        BearTrapJoinPriority.Decision decision = BearTrapJoinPriority.decide(self, List.of(self));

        assertEquals(BearTrapJoinPriority.Outcome.JOIN_DISABLED, decision.outcome());
    }

    @Test
    void aSharedEmulatorSkipsJoiningUntilOneAccountIsMarked() {
        AccountDescriptor self = account(1L, "18", true, 50L, true, false);
        AccountDescriptor peer = account(2L, "18", true, 10L, true, false);

        BearTrapJoinPriority.Decision decision = BearTrapJoinPriority.decide(self, List.of(self, peer));

        assertEquals(BearTrapJoinPriority.Outcome.SHARED_UNMARKED, decision.outcome());
        assertFalse(decision.join());
    }

    @Test
    void accountsThatTakeTurnsAllJoinWithoutBeingMarked() {
        AccountDescriptor self = account(1L, "18", true, 10L, true, false);
        AccountDescriptor peer = account(2L, "18", true, 90L, true, true);
        self.setConfig(ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL, true);

        assertTrue(BearTrapJoinPriority.decide(self, List.of(self, peer)).join());
    }

    @Test
    void theMarkedAccountJoinsOnASharedEmulator() {
        AccountDescriptor self = account(1L, "18", true, 10L, true, true);
        AccountDescriptor peer = account(2L, "18", true, 90L, true, false);

        BearTrapJoinPriority.Decision decision = BearTrapJoinPriority.decide(self, List.of(self, peer));

        assertTrue(decision.join());
        assertTrue(decision.sharedEmulator());
        assertEquals(BearTrapJoinPriority.Outcome.SHARED_UNMARKED,
                BearTrapJoinPriority.decide(peer, List.of(self, peer)).outcome());
    }

    @Test
    void twoMarkedAccountsKeepTheHigherProfilePriority() {
        AccountDescriptor lower = account(1L, "18", true, 10L, true, true);
        AccountDescriptor higher = account(2L, "18", true, 40L, true, true);

        assertEquals(BearTrapJoinPriority.Outcome.SHARED_OTHER_ACCOUNT,
                BearTrapJoinPriority.decide(lower, List.of(lower, higher)).outcome());
        assertTrue(BearTrapJoinPriority.decide(higher, List.of(lower, higher)).join());
    }

    @Test
    void equalPriorityKeepsTheLowerAccountId() {
        AccountDescriptor first = account(4L, "18", true, 10L, true, true);
        AccountDescriptor second = account(9L, "18", true, 10L, true, true);

        assertTrue(BearTrapJoinPriority.decide(first, List.of(first, second)).join());
        assertEquals(BearTrapJoinPriority.Outcome.SHARED_OTHER_ACCOUNT,
                BearTrapJoinPriority.decide(second, List.of(first, second)).outcome());
    }

    @Test
    void aDisabledProfileOnTheSameEmulatorDoesNotBlockJoining() {
        AccountDescriptor self = account(1L, "18", true, 10L, true, false);
        AccountDescriptor disabled = account(2L, "18", false, 90L, true, true);

        BearTrapJoinPriority.Decision decision = BearTrapJoinPriority.decide(self, List.of(self, disabled));

        assertTrue(decision.join());
        assertFalse(decision.sharedEmulator());
    }

    private static AccountDescriptor account(long id, String emulator, boolean enabled, long priority,
                                             boolean join, boolean priorityJoiner) {
        AccountDescriptor profile = new AccountDescriptor(id, "account-" + id, emulator, enabled, priority, 0L);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_JOIN_RALLY_BOOL, join);
        profile.setConfig(ConfigurationKeyEnum.BEAR_TRAP_JOIN_PRIORITY_BOOL, priorityJoiner);
        return profile;
    }
}
