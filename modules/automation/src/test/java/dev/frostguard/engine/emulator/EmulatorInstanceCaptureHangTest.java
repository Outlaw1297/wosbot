package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.android.ddmlib.IDevice;
import com.android.ddmlib.IShellOutputReceiver;
import com.android.ddmlib.TimeoutException;

class EmulatorInstanceCaptureHangTest {

    /** Live, 26 Dec 2026 14:30: three attempts timed out after 8 seconds with receivedBytes=0. */
    @Test
    void threeTimeoutsWithoutDataCountAsAHang() {
        Instance emulator = new Instance((attempt, receiver) -> {
            throw new TimeoutException();
        });

        assertThrows(RuntimeException.class, () -> emulator.captureScreenshot("1"));

        assertEquals(List.of("1"), emulator.hangs);
    }

    @Test
    void aPartialFrameOrAnotherErrorIsNotAHang() {
        Instance partial = new Instance((attempt, receiver) -> {
            if (attempt == 2) {
                receiver.addOutput(new byte[] {1, 2, 3}, 0, 3);
            }
            throw new TimeoutException();
        });
        assertThrows(RuntimeException.class, () -> partial.captureScreenshot("1"));

        Instance closed = new Instance((attempt, receiver) -> {
            throw new java.io.IOException("connection refused");
        });
        assertThrows(RuntimeException.class, () -> closed.captureScreenshot("1"));

        assertEquals(List.of(), partial.hangs);
        assertEquals(List.of(), closed.hangs);
    }

    private interface Screencap {
        void run(int attempt, IShellOutputReceiver receiver) throws Exception;
    }

    private static final class Instance extends EmulatorInstance {
        private final List<String> hangs = new ArrayList<>();
        private final IDevice device;
        private int attempts;

        private Instance(Screencap screencap) {
            super("unused-capture-hang-test-backend");
            device = (IDevice) Proxy.newProxyInstance(IDevice.class.getClassLoader(), new Class<?>[] {IDevice.class},
                    (proxy, method, args) -> {
                        if (method.getName().equals("executeShellCommand")) {
                            screencap.run(++attempts, (IShellOutputReceiver) args[1]);
                        }
                        return method.getName().equals("isOnline") ? Boolean.TRUE : null;
                    });
        }

        @Override
        protected void onScreenCaptureHung(String idx, String detail) {
            hangs.add(idx);
        }

        @Override
        protected void initBridge() {
            // No ADB server in unit tests.
        }

        @Override
        protected IDevice findDevice(String idx) {
            return device;
        }

        @Override
        protected String getDeviceSerial(String idx) {
            return "127.0.0.1:16416";
        }

        @Override
        public void launchEmulator(String idx) {
            throw new AssertionError("A capture never launches");
        }

        @Override
        public void closeEmulator(String idx) {
            throw new AssertionError("A capture never closes");
        }

        @Override
        public boolean isRunning(String idx) {
            return true;
        }
    }
}
