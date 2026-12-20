package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class EmulatorInstanceStopTest {

    @Test
    void closingAHungInstanceForceClosesItSoTheNextPassLaunchesAFreshOne() throws Exception {
        // 20 Dec 2026: MuMu instance 1 ignored shutdown_player at the end of every profile
        // pass, so the next pass reused the frozen instance and its screen capture failed
        // every 6.5 minutes for six hours until the process was closed by hand.
        Instance emulator = new Instance();
        emulator.stopsOnForce = true;

        EmulatorRestart.StopEvidence evidence = emulator.stopEmulator("1", millis -> emulator.slept += millis);

        assertEquals(EmulatorRestart.StopEvidence.FORCED, evidence);
        assertEquals(List.of("close", "force"), emulator.lifecycleCalls());
        assertEquals(EmulatorRestart.STOP_WAIT.toMillis(), emulator.slept, "one bounded shutdown wait");
    }

    @Test
    void closingAnInstanceThatStopsNormallyNeverForceClosesOrRelaunches() throws Exception {
        Instance emulator = new Instance();
        emulator.stopsOnClose = true;

        EmulatorRestart.StopEvidence evidence = emulator.stopEmulator("1", millis -> emulator.slept += millis);

        assertEquals(EmulatorRestart.StopEvidence.STOPPED, evidence);
        assertEquals(List.of("close"), emulator.lifecycleCalls());
        assertEquals(0, emulator.slept);
    }

    private static final class Instance extends EmulatorInstance {
        final List<String> calls = new ArrayList<>();
        boolean stopsOnClose;
        boolean stopsOnForce;
        boolean running = true;
        long slept;

        Instance() {
            super("unused-stop-test-backend");
        }

        @Override
        protected void initBridge() {
            // The stop path never talks to ADB.
        }

        List<String> lifecycleCalls() {
            return calls.stream().filter(call -> !call.equals("probe")).toList();
        }

        @Override
        protected String getDeviceSerial(String idx) {
            throw new AssertionError("No live device");
        }

        @Override
        public void launchEmulator(String idx) {
            calls.add("launch");
        }

        @Override
        public void closeEmulator(String idx) {
            calls.add("close");
            if (stopsOnClose) {
                running = false;
            }
        }

        @Override
        public boolean isRunning(String idx) {
            calls.add("probe");
            return running;
        }

        @Override
        protected boolean forceStopEmulator(String idx) {
            calls.add("force");
            if (stopsOnForce) {
                running = false;
            }
            return stopsOnForce;
        }
    }
}
