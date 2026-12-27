package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.android.ddmlib.IDevice;
import com.android.ddmlib.TimeoutException;

import dev.frostguard.engine.error.ADBConnectionException;

class EmulatorInstanceCommandHangTest {

    /**
     * Live, 26 Dec 2026 23:47: the game check timed out eight times, the ADB restart then lost the
     * device, and the recovery closed the frozen instance without a recording.
     */
    @Test
    void timedOutCommandsAreReportedBeforeTheRecoveryClosesTheInstance() {
        Instance emulator = new Instance(8, true);

        assertThrows(ADBConnectionException.class, () -> emulator.withRetries("1", emulator::command, "running"));

        assertEquals("hung", emulator.events.get(0));
        assertEquals("close", emulator.events.get(1));
        assertEquals(1, emulator.events.stream().filter("hung"::equals).count());
    }

    @Test
    void aFewSlowCommandsBeforeALostDeviceAreNotAHang() {
        Instance emulator = new Instance(EmulatorInstance.HUNG_COMMAND_TIMEOUTS - 1, true);

        assertThrows(ADBConnectionException.class, () -> emulator.withRetries("1", emulator::command, "running"));

        assertEquals("close", emulator.events.get(0));
    }

    @Test
    void aClosedOrBootingInstanceIsNotAHang() {
        Instance emulator = new Instance(8, false);

        assertThrows(ADBConnectionException.class, () -> emulator.withRetries("1", emulator::command, "running"));

        assertEquals("close", emulator.events.get(0));
    }

    private static final class Instance extends EmulatorInstance {
        private final List<String> events = new ArrayList<>();
        private final int failures;
        private final boolean timeout;
        private int commands;
        private boolean running = true;
        private final IDevice device = (IDevice) Proxy.newProxyInstance(IDevice.class.getClassLoader(),
                new Class<?>[] {IDevice.class},
                (proxy, method, args) -> method.getName().equals("isOnline") ? Boolean.TRUE : null);

        private Instance(int failures, boolean timeout) {
            super("unused-command-hang-test-backend");
            this.failures = failures;
            this.timeout = timeout;
        }

        private String command(IDevice ignored) {
            commands++;
            throw new RuntimeException(timeout ? new TimeoutException() : new java.io.IOException("connection refused"));
        }

        @Override
        protected void onInstanceHung(String idx, String detail) {
            events.add("hung");
        }

        @Override
        protected IDevice findDevice(String idx) {
            return commands < failures ? device : null;
        }

        @Override
        protected void pause(long ms) {
            // The retry pauses add nothing to these decisions.
        }

        @Override
        protected void initBridge() {
            // No ADB server in unit tests.
        }

        @Override
        public void restartAdb() {
            // No ADB server in unit tests.
        }

        @Override
        protected String getDeviceSerial(String idx) {
            return "127.0.0.1:16416";
        }

        @Override
        public void launchEmulator(String idx) {
            // Ends the recovery here, before its 15-second launch wait.
            throw new IllegalStateException("not launched in unit tests");
        }

        @Override
        public void closeEmulator(String idx) {
            events.add("close");
            running = false;
        }

        @Override
        public boolean isRunning(String idx) {
            return running;
        }
    }
}
