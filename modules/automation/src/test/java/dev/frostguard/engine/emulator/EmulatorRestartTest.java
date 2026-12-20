package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class EmulatorRestartTest {

    @Test
    void normalShutdownIsConfirmedBeforeRelaunchWithoutForce() throws Exception {
        FakeEmulator emulator = new FakeEmulator();
        emulator.stopsOnClose = true;

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.restart("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.STOPPED, evidence);
        assertEquals(List.of("close", "probe", "launch"), emulator.calls);
    }

    @Test
    void hungInstanceThatIgnoresShutdownIsForceClosedThenRelaunched() throws Exception {
        // 17 Dec 2026: MuMu kept reporting start_finished after shutdown_player, so every
        // relaunch reused the frozen instance and the ADB retries looped for hours.
        FakeEmulator emulator = new FakeEmulator();
        emulator.stopsOnForce = true;

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.restart("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.FORCED, evidence);
        assertEquals(1, count(emulator.calls, "force"));
        assertTrue(emulator.calls.indexOf("force") < emulator.calls.indexOf("launch"),
                "the frozen instance must be closed before relaunch: " + emulator.calls);
        assertEquals(EmulatorRestart.STOP_WAIT.toMillis() + EmulatorRestart.LAUNCH_SETTLE_MS, emulator.sleptMillis,
                "one bounded shutdown wait, then the launch settle");
    }

    @Test
    void failedForceCloseIsReportedAndTheInstanceIsStillLaunched() throws Exception {
        FakeEmulator emulator = new FakeEmulator();

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.restart("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.STILL_RUNNING, evidence);
        assertEquals(1, count(emulator.calls, "force"));
        assertEquals("launch", emulator.calls.get(emulator.calls.size() - 1));
        assertEquals(EmulatorRestart.STOP_WAIT.toMillis() + EmulatorRestart.LAUNCH_SETTLE_MS, emulator.sleptMillis,
                "no second wait after the force-close itself failed");
    }

    @Test
    void instanceStillUpAfterAReportedForceCloseWaitsOnceMoreThenLaunches() throws Exception {
        FakeEmulator emulator = new FakeEmulator();
        emulator.forceReportsSuccess = true;

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.restart("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.STILL_RUNNING, evidence);
        assertEquals("launch", emulator.calls.get(emulator.calls.size() - 1));
        assertEquals(2 * EmulatorRestart.STOP_WAIT.toMillis() + EmulatorRestart.LAUNCH_SETTLE_MS,
                emulator.sleptMillis, "both shutdown waits stay bounded");
    }

    @Test
    void stopForceClosesAHungInstanceAndNeverLaunchesIt() throws Exception {
        FakeEmulator emulator = new FakeEmulator();
        emulator.stopsOnForce = true;

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.stop("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.FORCED, evidence);
        assertEquals(List.of("close", "probe", "force", "probe"), emulator.calls);
        assertEquals(EmulatorRestart.STOP_WAIT.toMillis(), emulator.sleptMillis);
    }

    @Test
    void stopThatCannotCloseTheInstanceReportsItStillRunningWithoutLaunching() throws Exception {
        FakeEmulator emulator = new FakeEmulator();

        EmulatorRestart.StopEvidence evidence = EmulatorRestart.stop("1", emulator, emulator::sleep);

        assertEquals(EmulatorRestart.StopEvidence.STILL_RUNNING, evidence);
        assertEquals(0, count(emulator.calls, "launch"));
        assertEquals(EmulatorRestart.STOP_WAIT.toMillis(), emulator.sleptMillis);
    }

    private static long count(List<String> calls, String call) {
        return calls.stream().filter(call::equals).count();
    }

    private static final class FakeEmulator implements EmulatorRestart.Lifecycle {
        final List<String> calls = new ArrayList<>();
        boolean stopsOnClose;
        boolean stopsOnForce;
        boolean forceReportsSuccess;
        boolean running = true;
        long sleptMillis;

        @Override
        public void close() {
            calls.add("close");
            if (stopsOnClose) {
                running = false;
            }
        }

        @Override
        public boolean isRunning() {
            if (calls.isEmpty() || !"probe".equals(calls.get(calls.size() - 1))) {
                calls.add("probe");
            }
            return running;
        }

        @Override
        public boolean forceStop() {
            calls.add("force");
            if (stopsOnForce) {
                running = false;
            }
            return stopsOnForce || forceReportsSuccess;
        }

        @Override
        public void launch() {
            calls.add("launch");
        }

        void sleep(long millis) {
            sleptMillis += millis;
        }
    }
}
