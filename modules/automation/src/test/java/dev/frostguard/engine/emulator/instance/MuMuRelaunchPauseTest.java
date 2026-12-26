package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class MuMuRelaunchPauseTest {

    private long now = 1_000;
    private final List<Long> waits = new ArrayList<>();
    private final MuMuRelaunchPause pause = new MuMuRelaunchPause(() -> now, millis -> {
        waits.add(millis);
        now += millis;
    });

    @Test
    void waitsOnlyForTheRestOfTheGap() {
        pause.closed("1");
        now += 3_000;

        assertTrue(pause.awaitBeforeLaunch("1"));

        assertEquals(List.of(7_000L), waits);
    }

    @Test
    void doesNotDelayAFirstLaunchAnotherInstanceOrALateRelaunch() {
        assertTrue(pause.awaitBeforeLaunch("1"));
        pause.closed("1");
        assertTrue(pause.awaitBeforeLaunch("0"));
        now += 10_000;
        assertTrue(pause.awaitBeforeLaunch("1"));

        assertEquals(List.of(), waits);
    }

    @Test
    void anInterruptedWaitDoesNotLaunchAndKeepsTheInterrupt() {
        MuMuRelaunchPause interrupted = new MuMuRelaunchPause(() -> now, millis -> {
            throw new InterruptedException();
        });
        interrupted.closed("1");

        assertFalse(interrupted.awaitBeforeLaunch("1"));
        assertTrue(Thread.interrupted());
    }

    @Test
    void aShutdownAndAForcedCloseBothDelayTheNextLaunch() {
        MuMuEmulatorInstance mumu = mumu();

        mumu.closeEmulator("1");
        mumu.launchEmulator("1");
        assertEquals(List.of(10_000L), waits);

        mumu.forceStopEmulator("1");
        mumu.launchEmulator("1");
        assertEquals(List.of(10_000L, 10_000L), waits);
    }

    /** MuMuManager does not exist at this path, so no real instance is touched. */
    private MuMuEmulatorInstance mumu() {
        MuMuHostWatchdog healthy = new MuMuHostWatchdog(new MuMuHostWatchdog.Host() {
            @Override
            public Optional<List<MuMuHostWatchdog.HostProcess>> snapshot() {
                return Optional.of(List.of());
            }

            @Override
            public boolean killMain(long pid) {
                throw new AssertionError("nothing to close");
            }
        }, () -> now);
        return new MuMuEmulatorInstance("C:/missing-mumu/shell", healthy,
                new MuMuInstanceProcesses(() -> Optional.of("")), pause, NoFreezeRecorder.create()) {
            @Override
            protected void initBridge() {
                // No ADB server in unit tests.
            }
        };
    }
}
