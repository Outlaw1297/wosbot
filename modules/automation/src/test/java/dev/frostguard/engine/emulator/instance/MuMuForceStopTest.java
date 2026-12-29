package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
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

    /** Command lines as MuMu 6.8.15 logs them with both instances up (22 Dec 2026). */
    private static final String BOTH_INSTANCES = """
            #< CLIXML
            MuMuNxDevice.exe 42460 "C:\\Program Files\\Netease\\MuMuPlayer\\\\nx_device\\15.0\\shell\\MuMuNxDevice.exe" -v 1 --vm MuMuPlayerGlobal-15.0-1
            MuMuNxDevice.exe 360092 "C:\\Program Files\\Netease\\MuMuPlayer\\\\nx_device\\15.0\\shell\\MuMuNxDevice.exe" --vm MuMuPlayerGlobal-15.0-0
            """;

    @Test
    void findsOnlyTheProcessThatCarriesTheInstancesVmName() {
        assertEquals(List.of(360092L), MuMuInstanceProcesses.parse(BOTH_INSTANCES, "0"));
        assertEquals(List.of(42460L), MuMuInstanceProcesses.parse(BOTH_INSTANCES, "1"));
        assertEquals(List.of(), MuMuInstanceProcesses.parse(BOTH_INSTANCES, "5"));
        assertEquals(List.of(), MuMuInstanceProcesses.parse(
                "MuMuNxDevice.exe 7 \"C:\\x\\MuMuNxDevice.exe\" -v 10 --vm MuMuPlayerGlobal-15.0-10", "0"));
    }

    @Test
    void ignoresTheSharedHostAndProcessesWithoutAReadableCommandLine() {
        assertEquals(List.of(), MuMuInstanceProcesses.parse(
                "MuMuNxMain.exe 476340 \"C:\\x\\MuMuNxMain.exe\" --vm MuMuPlayerGlobal-15.0-0", "0"));
        assertEquals(List.of(), MuMuInstanceProcesses.parse("MuMuNxDevice.exe 9 ", "0"));
        assertEquals(List.of(), MuMuInstanceProcesses.parse("", "0"));
    }

    /**
     * Live, 22 Dec 2026: MuMu reported pid 165, which did not exist, for the hung instance 0. The
     * forced close must end the process that carries its VM name without asking MuMu for a pid.
     */
    @Test
    void forceClosesTheNamedProcessEvenWhenMuMuCannotNameIt() {
        RecordingMuMu mumu = new RecordingMuMu(Optional.of(BOTH_INSTANCES));

        assertTrue(mumu.forceStopEmulator("0"));

        assertEquals(List.of(360092L), mumu.closed);
    }

    @Test
    void doesNotClaimAHungInstanceStoppedWhenItsProcessesCannotBeRead() {
        RecordingMuMu mumu = new RecordingMuMu(Optional.empty());

        assertFalse(mumu.forceStopEmulator("0"));

        assertEquals(List.of(), mumu.closed);
    }

    /** MuMuManager does not exist at this path, so only the process list can name a pid. */
    private static final class RecordingMuMu extends MuMuEmulatorInstance {
        private final List<Long> closed = new ArrayList<>();

        private RecordingMuMu(Optional<String> processes) {
            super("C:/missing-mumu/shell", MuMuHostWatchdog.forWindows(), new MuMuInstanceProcesses(() -> processes),
                    MuMuRelaunchPause.realTime(), NoFreezeRecorder.create());
        }

        @Override
        protected void initBridge() {
            // No ADB server in unit tests.
        }

        @Override
        protected boolean forceClose(String identifier, long pid) {
            closed.add(pid);
            return true;
        }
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
