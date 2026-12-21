package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.lang.reflect.Proxy;

import org.junit.jupiter.api.Test;

import com.android.ddmlib.IDevice;

class EmulatorInstanceStatusCacheTest {

    @Test
    void tenAdbActionsInARowProbeTheEmulatorStateOnce() {
        // 20 Dec 2026: every tap, swipe and screencap probed MuMu's player_state first,
        // and each probe leaked a MuMuNxMain thread (121,808 threads after two days).
        Instance emulator = new Instance();

        for (int i = 0; i < 10; i++) {
            assertEquals("done", emulator.withRetries("1", device -> "done", "tap"));
        }

        assertEquals(1, emulator.probes);
    }

    @Test
    void repeatedStatusChecksInsideTheCacheWindowProbeOnce() {
        Instance emulator = new Instance();

        for (int i = 0; i < 5; i++) {
            assertTrue(emulator.isRunningCached("1"));
        }

        assertEquals(1, emulator.probes);
    }

    @Test
    void invalidatingTheCacheProbesTheLiveStateAgain() {
        Instance emulator = new Instance();
        assertTrue(emulator.isRunningCached("1"));

        emulator.running = false;
        emulator.invalidateAllCaches("1");

        assertFalse(emulator.isRunningCached("1"));
        assertEquals(2, emulator.probes);
    }

    @Test
    void eachEmulatorKeepsItsOwnCachedState() {
        Instance emulator = new Instance();

        emulator.isRunningCached("0");
        emulator.isRunningCached("1");
        emulator.isRunningCached("0");

        assertEquals(2, emulator.probes);
    }

    @Test
    void liveChecksStillProbeEveryTime() {
        Instance emulator = new Instance();

        emulator.isRunningCached("1");
        emulator.isRunning("1");
        emulator.isRunning("1");

        assertEquals(3, emulator.probes);
    }

    private static final class Instance extends EmulatorInstance {
        private final IDevice onlineDevice = (IDevice) Proxy.newProxyInstance(
                IDevice.class.getClassLoader(),
                new Class<?>[] {IDevice.class},
                (proxy, method, args) -> method.getName().equals("isOnline") ? Boolean.TRUE : null);
        int probes;
        boolean running = true;

        Instance() {
            super("unused-status-cache-test-backend");
        }

        @Override
        protected void initBridge() {
            // The cached status path never talks to ADB.
        }

        @Override
        protected IDevice findDevice(String idx) {
            return onlineDevice;
        }

        @Override
        protected String getDeviceSerial(String idx) {
            throw new AssertionError("No live device");
        }

        @Override
        public void launchEmulator(String idx) {
            throw new AssertionError("Status checks never launch");
        }

        @Override
        public void closeEmulator(String idx) {
            throw new AssertionError("Status checks never close");
        }

        @Override
        public boolean isRunning(String idx) {
            probes++;
            return running;
        }

        @Override
        protected boolean forceStopEmulator(String idx) {
            throw new AssertionError("Status checks never force-close");
        }
    }
}
