package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.OptionalLong;

import org.junit.jupiter.api.Test;

class MuMuForceStopTest {

    /** {@code MuMuManager info -v 1} for a running instance, MuMu 6.8.15 (17 Dec 2026). */
    private static final String RUNNING_INFO = """
            {
              "adb_host_ip": "127.0.0.1",
              "adb_port": 16416,
              "android_version": "15.0",
              "error_code": 0,
              "index": "1",
              "is_android_started": true,
              "is_main": false,
              "is_process_started": true,
              "name": "Farms",
              "pid": 23484,
              "player_state": "start_finished"
            }
            """;

    /** The same instance after it was closed: no pid. */
    private static final String STOPPED_INFO = """
            {
              "android_version": "15.0",
              "error_code": 0,
              "index": "1",
              "is_android_started": false,
              "is_main": false,
              "is_process_started": false,
              "name": "Farms"
            }
            """;

    @Test
    void readsThePidOfTheRequestedRunningInstance() {
        assertEquals(OptionalLong.of(23484), MuMuEmulatorInstance.instancePid(RUNNING_INFO, "1"));
        assertEquals(OptionalLong.of(23484),
                MuMuEmulatorInstance.instancePid("current select player index: 1\n" + RUNNING_INFO, "1"));
    }

    @Test
    void neverReturnsAPidForAnotherOrStoppedInstance() {
        assertEquals(OptionalLong.empty(), MuMuEmulatorInstance.instancePid(RUNNING_INFO, "0"));
        assertEquals(OptionalLong.empty(), MuMuEmulatorInstance.instancePid(STOPPED_INFO, "1"));
        assertEquals(OptionalLong.empty(), MuMuEmulatorInstance.instancePid("not json", "1"));
        assertEquals(OptionalLong.empty(), MuMuEmulatorInstance.instancePid("", "1"));
        assertEquals(OptionalLong.empty(), MuMuEmulatorInstance.instancePid(null, "1"));
    }

    @Test
    void onlyPerInstanceMuMuProcessesMayBeForceClosed() {
        assertTrue(MuMuEmulatorInstance.isInstanceProcess(
                "C:\\Program Files\\Netease\\MuMuPlayer\\nx_device\\15.0\\shell\\MuMuNxDevice.exe"));
        assertTrue(MuMuEmulatorInstance.isInstanceProcess("C:\\MuMu\\shell\\MuMuVMMHeadless.exe"));
        // The shared multi-instance window would take every instance down with it.
        assertFalse(MuMuEmulatorInstance.isInstanceProcess(
                "C:\\Program Files\\Netease\\MuMuPlayer\\nx_main\\MuMuNxMain.exe"));
        assertFalse(MuMuEmulatorInstance.isInstanceProcess("C:\\Windows\\System32\\svchost.exe"));
        assertFalse(MuMuEmulatorInstance.isInstanceProcess(""));
        assertFalse(MuMuEmulatorInstance.isInstanceProcess(null));
    }
}
