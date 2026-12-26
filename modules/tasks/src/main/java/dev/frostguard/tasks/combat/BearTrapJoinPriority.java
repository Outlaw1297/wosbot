package dev.frostguard.tasks.combat;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Stream;

import dev.frostguard.api.configs.ConfigurationKeyEnum;
import dev.frostguard.api.domain.AccountDescriptor;

/**
 * Bear Trap keeps one character on a shared emulator for the whole window.
 * Joining is limited to the marked account so the other characters do not
 * contend for the same rallies. Accounts that take turns all join, because
 * each of them has its own marches to send.
 */
final class BearTrapJoinPriority {

    enum Outcome {
        JOIN,
        JOIN_DISABLED,
        SHARED_UNMARKED,
        SHARED_OTHER_ACCOUNT
    }

    record Decision(Outcome outcome, boolean sharedEmulator) {
        boolean join() {
            return outcome == Outcome.JOIN;
        }
    }

    private BearTrapJoinPriority() {
    }

    static Decision decide(AccountDescriptor self, List<AccountDescriptor> accounts) {
        if (self == null || !flag(self, ConfigurationKeyEnum.BEAR_TRAP_JOIN_RALLY_BOOL)) {
            return new Decision(Outcome.JOIN_DISABLED, false);
        }
        if (flag(self, ConfigurationKeyEnum.BEAR_TRAP_TAKE_TURNS_BOOL)) {
            return new Decision(Outcome.JOIN, false);
        }
        List<AccountDescriptor> peers = peersOnEmulator(self, accounts);
        if (peers.isEmpty()) {
            return new Decision(Outcome.JOIN, false);
        }
        if (!flag(self, ConfigurationKeyEnum.BEAR_TRAP_JOIN_PRIORITY_BOOL)) {
            return new Decision(Outcome.SHARED_UNMARKED, true);
        }
        if (self.getId() == null || !self.getId().equals(winnerId(self, peers))) {
            return new Decision(Outcome.SHARED_OTHER_ACCOUNT, true);
        }
        return new Decision(Outcome.JOIN, true);
    }

    private static List<AccountDescriptor> peersOnEmulator(AccountDescriptor self, List<AccountDescriptor> accounts) {
        String emulator = self.getEmulatorNumber();
        if (emulator == null || emulator.isBlank() || accounts == null) {
            return List.of();
        }
        return accounts.stream()
                .filter(other -> other != null && other.getId() != null && !other.getId().equals(self.getId()))
                .filter(other -> Boolean.TRUE.equals(other.getEnabled()))
                .filter(other -> emulator.equals(other.getEmulatorNumber()))
                .toList();
    }

    private static Long winnerId(AccountDescriptor self, List<AccountDescriptor> peers) {
        return Stream.concat(Stream.of(self), peers.stream())
                .filter(account -> flag(account, ConfigurationKeyEnum.BEAR_TRAP_JOIN_RALLY_BOOL))
                .filter(account -> flag(account, ConfigurationKeyEnum.BEAR_TRAP_JOIN_PRIORITY_BOOL))
                .min(Comparator
                        .comparingLong(BearTrapJoinPriority::priority).reversed()
                        .thenComparingLong(account -> account.getId()))
                .map(AccountDescriptor::getId)
                .orElse(null);
    }

    private static long priority(AccountDescriptor account) {
        Long priority = account.getPriority();
        return priority == null ? 0L : priority;
    }

    private static boolean flag(AccountDescriptor account, ConfigurationKeyEnum key) {
        return Boolean.TRUE.equals(account.getConfig(key, Boolean.class));
    }
}
