package dev.frostguard.engine.emulator;

import java.time.Duration;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Restarts one emulator instance and proves the old one stopped first.
 *
 * <p>A hung MuMu instance keeps reporting {@code start_finished} and ignores
 * {@code shutdown_player}; relaunching it changes nothing, so the ADB retries
 * failed again every 75 seconds for hours (17 Dec 2026). When the instance still
 * reports running after the shutdown wait, its backend force-closes the process.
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
        lifecycle.close();
        StopEvidence evidence;
        if (awaitStopped(lifecycle, sleeper)) {
            evidence = StopEvidence.STOPPED;
        } else {
            LOG.warn("Emulator {} still reports running {} seconds after shutdown; force-closing its process",
                    idx, STOP_WAIT.toSeconds());
            if (lifecycle.forceStop() && awaitStopped(lifecycle, sleeper)) {
                evidence = StopEvidence.FORCED;
                LOG.warn("Emulator {} stopped after a forced close", idx);
            } else {
                evidence = StopEvidence.STILL_RUNNING;
                LOG.error("Emulator {} still reports running after a forced close attempt; "
                        + "close it in the emulator's own manager if recovery keeps failing", idx);
            }
        }
        lifecycle.launch();
        sleeper.sleep(LAUNCH_SETTLE_MS);
        return evidence;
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
