package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.AccountDescriptor;

class TaskQueueEmulatorSweepTest {

    @Test
    void probesEachSharedEmulatorOnceAndSkipsDisabledProfiles() {
        // 20 Dec 2026: three profiles share emulator 0 and two share emulator 1. The sweep
        // probed MuMu once per profile, and each probe leaked a MuMuNxMain thread.
        List<AccountDescriptor> accounts = List.of(
                account(1L, "0", true),
                account(2L, "1", true),
                account(3L, "0", true),
                account(4L, "1", true),
                account(5L, "0", true),
                account(6L, "2", false),
                account(7L, " ", true));
        List<String> probes = new ArrayList<>();

        Set<String> running = TaskQueue.runningEnabledEmulators(accounts, emulator -> {
            probes.add(emulator);
            return emulator.equals("1");
        }, (emulator, ex) -> {
            throw new AssertionError("unexpected probe failure for " + emulator);
        });

        assertEquals(List.of("0", "1"), probes);
        assertEquals(Set.of("1"), running);
    }

    @Test
    void aFailedProbeIsReportedAndTheOtherEmulatorsAreStillChecked() {
        List<AccountDescriptor> accounts = List.of(account(1L, "0", true), account(2L, "1", true));
        List<String> failures = new ArrayList<>();

        Set<String> running = TaskQueue.runningEnabledEmulators(accounts, emulator -> {
            if (emulator.equals("0")) {
                throw new IllegalStateException("manager unavailable");
            }
            return true;
        }, (emulator, ex) -> failures.add(emulator + ": " + ex.getMessage()));

        assertEquals(List.of("0: manager unavailable"), failures);
        assertEquals(Set.of("1"), running);
    }

    private static AccountDescriptor account(long id, String emulator, boolean enabled) {
        AccountDescriptor account = new AccountDescriptor(id);
        account.setEmulatorNumber(emulator);
        account.setEnabled(enabled);
        return account;
    }
}
