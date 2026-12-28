package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;
import java.util.ArrayDeque;
import java.util.Deque;

import org.junit.jupiter.api.Test;

import com.android.ddmlib.IDevice;
import com.android.ddmlib.IShellOutputReceiver;

import dev.frostguard.engine.error.ADBConnectionException;

class EmulatorInstanceAdbIsolationTest {

    @Test
    void oneUnreachableEmulatorKeepsTheBridgeOtherEmulatorsUse() {
        Instance emulator = new Instance();
        emulator.othersOnline = true;

        emulator.restartAdbIfShared("1", "installed");

        assertEquals(0, emulator.bridgeRestarts);
    }

    @Test
    void restartsTheBridgeWhenNoOtherEmulatorIsOnline() {
        Instance emulator = new Instance();

        emulator.restartAdbIfShared("1", "installed");

        assertEquals(1, emulator.bridgeRestarts);
    }

    @Test
    void recognizesTheEmulatorAliasOfALocalSerial() {
        assertTrue(EmulatorInstance.sameDevice("127.0.0.1:5555", "emulator-5554"));
        assertTrue(EmulatorInstance.sameDevice("emulator-5554", "127.0.0.1:5555"));
        assertFalse(EmulatorInstance.sameDevice("127.0.0.1:5555", "emulator-5556"));
        assertFalse(EmulatorInstance.sameDevice("127.0.0.1:5555", "127.0.0.1:5557"));
    }

    @Test
    void stoppedAndUnreachableEmulatorFailsWithoutRestartingAnything() {
        Instance emulator = new Instance();
        emulator.running = false;

        ADBConnectionException failure = assertThrows(ADBConnectionException.class,
                () -> emulator.withRetries("1", device -> "done", "running"));

        assertTrue(failure.getMessage().contains("is stopped"));
        assertEquals(1, emulator.lookups);
        assertEquals(0, emulator.bridgeRestarts);
    }

    @Test
    void reachableEmulatorReportedStoppedStillRunsTheAction() {
        Instance emulator = new Instance();
        emulator.running = false;
        emulator.fallback = device(null);

        assertEquals("done", emulator.withRetries("1", device -> "done", "tap"));
    }

    @Test
    void startupWaitsForAnEmulatorThatIsNotReachableYet() {
        Instance emulator = new Instance();
        emulator.running = false;
        emulator.setStartupInProgress("1", true);
        emulator.fallback = device(null);
        emulator.missingLookups = 1;

        assertEquals("done", emulator.withRetries("1", device -> "done", "installed"));
        assertEquals(2, emulator.lookups);
    }

    @Test
    void screencapDropsAStaleDeviceBeforeRetrying() {
        Instance emulator = new Instance();
        emulator.devices.add(device(new IllegalStateException("Connection refused")));
        emulator.fallback = device(null);

        assertEquals(2, emulator.captureScreenshot("1").getWidth());
        assertEquals(2, emulator.lookups);
    }

    private static IDevice device(RuntimeException failure) {
        return (IDevice) Proxy.newProxyInstance(
                IDevice.class.getClassLoader(),
                new Class<?>[] {IDevice.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "isOnline" -> Boolean.TRUE;
                    case "executeShellCommand" -> {
                        if (failure != null) {
                            throw failure;
                        }
                        byte[] frame = new byte[12 + 2 * 2 * 4];
                        frame[0] = 2;
                        frame[4] = 2;
                        frame[8] = 1;
                        ((IShellOutputReceiver) args[1]).addOutput(frame, 0, frame.length);
                        yield null;
                    }
                    default -> null;
                });
    }

    private static final class Instance extends EmulatorInstance {
        private final Deque<IDevice> devices = new ArrayDeque<>();
        private IDevice fallback;
        private boolean running = true;
        private boolean othersOnline;
        private int missingLookups;
        private int lookups;
        private int bridgeRestarts;

        Instance() {
            super("unused-adb-isolation-test-backend");
        }

        @Override
        protected void initBridge() {
        }

        @Override
        public void restartAdb() {
            bridgeRestarts++;
        }

        @Override
        protected boolean otherDeviceOnline(String idx) {
            return othersOnline;
        }

        @Override
        protected IDevice findDevice(String idx) {
            lookups++;
            if (missingLookups > 0) {
                missingLookups--;
                return null;
            }
            return devices.isEmpty() ? fallback : devices.removeFirst();
        }

        @Override
        protected String getDeviceSerial(String idx) {
            return "127.0.0.1:5557";
        }

        @Override
        public void launchEmulator(String idx) {
            throw new AssertionError("Unexpected emulator launch");
        }

        @Override
        public void closeEmulator(String idx) {
            throw new AssertionError("Unexpected emulator close");
        }

        @Override
        public boolean isRunning(String idx) {
            return running;
        }
    }
}
