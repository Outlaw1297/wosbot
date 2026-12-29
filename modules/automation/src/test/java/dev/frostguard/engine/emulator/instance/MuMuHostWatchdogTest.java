package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.frostguard.engine.emulator.instance.MuMuHostWatchdog.HostProcess;
import dev.frostguard.engine.emulator.instance.MuMuHostWatchdog.Outcome;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

class MuMuHostWatchdogTest {

    /** MuMuNxMain on 20 Dec 2026 after two days of bot polling, with no instance running. */
    private static final HostProcess LEAKED_MAIN = new HostProcess("MuMuNxMain.exe", 15316, 121_808, 367_148);
    private static final HostProcess HEALTHY_MAIN = new HostProcess("MuMuNxMain.exe", 15316, 450, 1_900);
    private static final HostProcess RUNNING_VM = new HostProcess("MuMuVMMHeadless.exe", 23484, 80, 900);

    private static final class FakeHost implements MuMuHostWatchdog.Host {
        Optional<List<HostProcess>> snapshot = Optional.of(List.of());
        boolean killSucceeds = true;
        int snapshots;
        final List<Long> killed = new ArrayList<>();

        @Override
        public Optional<List<HostProcess>> snapshot() {
            snapshots++;
            return snapshot;
        }

        @Override
        public boolean killMain(long pid) {
            killed.add(pid);
            return killSucceeds;
        }
    }

    private final FakeHost host = new FakeHost();
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final MuMuHostWatchdog watchdog = new MuMuHostWatchdog(host, now::get);

    @Test
    void restartsALeakedMainWhenNoInstanceIsRunning() {
        host.snapshot = Optional.of(List.of(LEAKED_MAIN));

        assertEquals(Outcome.RESTARTED, watchdog.beforeLaunch("1"));
        assertEquals(List.of(15316L), host.killed);
    }

    @Test
    void neverRestartsTheMainWhileAnyInstanceProcessRuns() {
        host.snapshot = Optional.of(List.of(LEAKED_MAIN, RUNNING_VM));
        assertEquals(Outcome.INSTANCE_RUNNING, watchdog.beforeLaunch("1"));

        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis());
        host.snapshot = Optional.of(List.of(LEAKED_MAIN, new HostProcess("mumunxdevice.exe", 777, 40, 300)));
        assertEquals(Outcome.INSTANCE_RUNNING, watchdog.beforeLaunch("0"));

        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis());
        host.snapshot = Optional.of(List.of(LEAKED_MAIN, new HostProcess("MuMuPlayer.exe", 778, 40, 300)));
        assertEquals(Outcome.INSTANCE_RUNNING, watchdog.beforeLaunch("0"));

        assertTrue(host.killed.isEmpty());
    }

    @Test
    void leavesAMainBelowTheThreadLimitAlone() {
        host.snapshot = Optional.of(List.of(HEALTHY_MAIN));
        assertEquals(Outcome.HEALTHY, watchdog.beforeLaunch("1"));

        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis());
        host.snapshot = Optional.of(List.of(
                new HostProcess("MuMuNxMain.exe", 15316, MuMuHostWatchdog.THREAD_LIMIT - 1, 60_000)));
        assertEquals(Outcome.HEALTHY, watchdog.beforeLaunch("1"));
        assertTrue(host.killed.isEmpty());

        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis());
        host.snapshot = Optional.of(List.of(
                new HostProcess("MuMuNxMain.exe", 15316, MuMuHostWatchdog.THREAD_LIMIT, 60_000)));
        assertEquals(Outcome.RESTARTED, watchdog.beforeLaunch("1"));
        assertEquals(List.of(15316L), host.killed);
    }

    @Test
    void probesTheHostAtMostOncePerInterval() {
        host.snapshot = Optional.of(List.of(HEALTHY_MAIN));

        assertEquals(Outcome.HEALTHY, watchdog.beforeLaunch("0"));
        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis() - 1);
        host.snapshot = Optional.of(List.of(LEAKED_MAIN));
        assertEquals(Outcome.NOT_DUE, watchdog.beforeLaunch("1"));
        assertEquals(1, host.snapshots);
        assertTrue(host.killed.isEmpty());

        now.addAndGet(1);
        assertEquals(Outcome.RESTARTED, watchdog.beforeLaunch("1"));
        assertEquals(2, host.snapshots);
    }

    @Test
    void aFailedProbeOrAMissingMainKillsNothing() {
        host.snapshot = Optional.empty();
        assertEquals(Outcome.PROBE_FAILED, watchdog.beforeLaunch("1"));

        now.addAndGet(MuMuHostWatchdog.RECHECK_INTERVAL.toMillis());
        host.snapshot = Optional.of(List.of(RUNNING_VM));
        assertEquals(Outcome.NOT_RUNNING, watchdog.beforeLaunch("1"));

        assertTrue(host.killed.isEmpty());
    }

    @Test
    void reportsAMainThatWouldNotClose() {
        host.snapshot = Optional.of(List.of(LEAKED_MAIN));
        host.killSucceeds = false;

        assertEquals(Outcome.KILL_FAILED, watchdog.beforeLaunch("1"));
        assertEquals(List.of(15316L), host.killed);
    }

    @Test
    void parsesTheWmiLinesAndIgnoresPowerShellProgressOutput() {
        String output = """
                #< CLIXML
                MuMuNxMain.exe 15316 121808 367148
                MuMuVMMHeadless.exe 23484 80 900
                <Objs Version="1.1.0.1"><Obj S="progress" RefId="0"></Obj></Objs>
                MuMuNxMain.exe 1 99999999999 1
                """;

        assertEquals(List.of(LEAKED_MAIN, RUNNING_VM), MuMuHostWatchdog.parseSnapshot(output));
        assertEquals(List.of(), MuMuHostWatchdog.parseSnapshot(""));
        assertEquals(List.of(), MuMuHostWatchdog.parseSnapshot(null));
    }

    @Test
    void everyMuMuLaunchChecksTheHostFirst() {
        host.snapshot = Optional.of(List.of(LEAKED_MAIN));
        MuMuEmulatorInstance mumu = new MuMuEmulatorInstance("C:/missing-mumu/shell", watchdog,
                new MuMuInstanceProcesses(java.util.Optional::empty), MuMuRelaunchPause.realTime(),
                NoFreezeRecorder.create()) {
            @Override
            protected void initBridge() {
                // No ADB server in unit tests.
            }
        };

        mumu.launchEmulator("1");

        assertEquals(1, host.snapshots);
        assertEquals(List.of(15316L), host.killed);
    }
}
