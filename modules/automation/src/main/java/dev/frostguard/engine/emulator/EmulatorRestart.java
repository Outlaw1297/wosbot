package dev.frostguard.engine.emulator;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Stops one emulator instance and proves it stopped, and restarts it on top of that.
 *
 * <p>A hung MuMu instance keeps reporting {@code start_finished} and ignores
 * {@code shutdown_player}. Relaunching it changed nothing, so the ADB retries failed
 * every 75 seconds for hours (17 Dec 2026); closing it at the end of a profile pass
 * changed nothing either, so the next pass reused the frozen instance and its screen
 * capture failed every 6.5 minutes for six hours (20 Dec 2026). When the instance
 * still reports running after the shutdown wait, its backend force-closes the process.
 */
final class EmulatorRestart {

    private static final Logger LOG = LoggerFactory.getLogger(EmulatorRestart.class);

    static final Duration STOP_WAIT = Duration.ofSeconds(30);
    static final long STOP_POLL_MS = 2_000;
    static final long LAUNCH_SETTLE_MS = 15_000;

    interface Lifecycle {
        void close();

        boolean isRunning();

        /** Force-closes the instance's own process; false when it could not. */
        boolean forceStop();

        void launch();
    }

    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    enum StopEvidence {
        /** The instance stopped after the normal shutdown. */
        STOPPED,
        /** The instance stopped only after its process was force-closed. */
        FORCED,
        /** The instance still reports running; it is launched anyway in case the probe is wrong. */
        STILL_RUNNING
    }

    private EmulatorRestart() {
    }

    static StopEvidence restart(String idx, Lifecycle lifecycle, Sleeper sleeper) throws InterruptedException {
        StopEvidence evidence = stop(idx, lifecycle, sleeper);
        lifecycle.launch();
        sleeper.sleep(LAUNCH_SETTLE_MS);
        return evidence;
    }

    /** Requests a normal shutdown and force-closes the process when the instance ignores it. */
    static StopEvidence stop(String idx, Lifecycle lifecycle, Sleeper sleeper) throws InterruptedException {
        lifecycle.close();
        if (awaitStopped(lifecycle, sleeper)) {
            return StopEvidence.STOPPED;
        }
        LOG.warn("Emulator {} still reports running {} seconds after shutdown; force-closing its process",
                idx, STOP_WAIT.toSeconds());
        if (lifecycle.forceStop() && awaitStopped(lifecycle, sleeper)) {
            LOG.warn("Emulator {} stopped after a forced close", idx);
            return StopEvidence.FORCED;
        }
        LOG.error("Emulator {} still reports running after a forced close attempt; "
                + "close it in the emulator's own manager if it keeps failing", idx);
        return StopEvidence.STILL_RUNNING;
    }

    private static boolean awaitStopped(Lifecycle lifecycle, Sleeper sleeper) throws InterruptedException {
        long waited = 0;
        while (waited < STOP_WAIT.toMillis()) {
            if (!lifecycle.isRunning()) {
                return true;
            }
            sleeper.sleep(STOP_POLL_MS);
            waited += STOP_POLL_MS;
        }
        return !lifecycle.isRunning();
    }
}
