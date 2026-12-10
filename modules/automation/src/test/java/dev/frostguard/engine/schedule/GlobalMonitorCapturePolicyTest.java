package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Set;

import org.junit.jupiter.api.Test;

class GlobalMonitorCapturePolicyTest {

    @Test
    void monitorsOnlyRunningSlottedOrReservedDevices() {
        assertTrue(GlobalMonitorService.shouldMonitorDevice(
                "0", true, Set.of("0"), Set.of()));
        assertTrue(GlobalMonitorService.shouldMonitorDevice(
                "2", true, Set.of(), Set.of("2")));
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                "1", true, Set.of("0"), Set.of()));
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                "0", false, Set.of("0"), Set.of()));
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                "", true, Set.of(""), Set.of()));
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                null, true, Set.of(), Set.of()));
    }

    @Test
    void skipsDevicesCurrentlyStartingUp() {
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                "0", true, Set.of("0"), Set.of(), Set.of("0")));
        assertFalse(GlobalMonitorService.shouldMonitorDevice(
                "2", true, Set.of(), Set.of("2"), Set.of("2")));
        assertTrue(GlobalMonitorService.shouldMonitorDevice(
                "0", true, Set.of("0"), Set.of(), Set.of("1")));
    }
}
