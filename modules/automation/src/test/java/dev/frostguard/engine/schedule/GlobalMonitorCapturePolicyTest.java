package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

import org.junit.jupiter.api.Test;

class GlobalMonitorCapturePolicyTest {

    @Test
    void monitorsOnlyRunningSlottedOrReservedDevices() {
        assertTrue(monitors("0", true, Set.of("0"), Set.of(), Set.of()));
        assertTrue(monitors("2", true, Set.of(), Set.of("2"), Set.of()));
        assertFalse(monitors("1", true, Set.of("0"), Set.of(), Set.of()));
        assertFalse(monitors("0", false, Set.of("0"), Set.of(), Set.of()));
        assertFalse(monitors("", true, Set.of(""), Set.of(), Set.of()));
        assertFalse(monitors(null, true, Set.of(), Set.of(), Set.of()));
    }

    @Test
    void skipsDevicesCurrentlyStartingUp() {
        assertFalse(monitors("0", true, Set.of("0"), Set.of(), Set.of("0")));
        assertFalse(monitors("2", true, Set.of(), Set.of("2"), Set.of("2")));
        assertTrue(monitors("0", true, Set.of("0"), Set.of(), Set.of("1")));
    }

    @Test
    void probesEachHeldDeviceOnceAndNeverProbesAnIdleEmulator() {
        // 20 Dec 2026: five profiles on two emulators probed MuMu every 5 seconds each,
        // including the idle emulator 0, and each probe leaked a MuMuNxMain thread.
        List<String> probes = new ArrayList<>();
        Predicate<String> monitor = GlobalMonitorService.monitorFilter(
                Set.of("1"), Set.of(), Set.of(), device -> {
                    probes.add(device);
                    return true;
                });

        List<Boolean> decisions = new ArrayList<>();
        for (String profileDevice : List.of("0", "0", "0", "1", "1")) {
            decisions.add(monitor.test(profileDevice));
        }

        assertEquals(List.of(false, false, false, true, true), decisions);
        assertEquals(List.of("1"), probes);
    }

    @Test
    void neverProbesADeviceThatIsStillStarting() {
        List<String> probes = new ArrayList<>();
        Predicate<String> monitor = GlobalMonitorService.monitorFilter(
                Set.of("1"), Set.of(), Set.of("1"), device -> {
                    probes.add(device);
                    return true;
                });

        assertFalse(monitor.test("1"));
        assertEquals(List.of(), probes);
    }

    private static boolean monitors(
            String device, boolean running, Set<String> slotted, Set<String> reserved, Set<String> starting) {
        return GlobalMonitorService.monitorFilter(slotted, reserved, starting, ignored -> running).test(device);
    }
}
