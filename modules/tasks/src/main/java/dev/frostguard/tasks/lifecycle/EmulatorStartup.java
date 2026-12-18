package dev.frostguard.tasks.lifecycle;

import java.time.LocalDateTime;
import java.util.function.BooleanSupplier;
import java.util.function.IntConsumer;
import java.util.function.LongConsumer;

import dev.frostguard.engine.emulator.EmulatorController;
import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.schedule.DelayedTask;

/**
 * Starts a stopped emulator for a startup routine with a bounded number of launches.
 *
 * <p>
 * One launch gets {@link StartupRecoveryPolicy#EMULATOR_LAUNCH_POLLS} checks. If the
 * emulator still is not running, its process is force-closed and it is launched once
 * more; after that the profile yields the slot for
 * {@link StartupRecoveryPolicy#EMULATOR_START_COOLDOWN}. On 17-18 Dec 2026 MuMu stayed in
 * {@code stopping} and ignored launch_player while the old loop relaunched every 10 s for
 * 11 hours.
 */
final class EmulatorStartup {

    interface Emulator {
        boolean isRunning();

        void launch();

        /** True when the instance's process is gone afterwards. */
        boolean forceClose();

        /** The emulator's own state from its last probe, for logs; empty when unknown. */
        String reportedState();

        static Emulator of(EmulatorController controller, String index) {
            return new Emulator() {
                @Override public boolean isRunning() { return controller.isRunning(index); }
                @Override public void launch() { controller.launchEmulator(index); }
                @Override public boolean forceClose() { return controller.forceCloseEmulator(index); }
                @Override public String reportedState() { return controller.reportedEmulatorState(index); }
            };
        }
    }

    interface Log {
        void info(String message);

        void warn(String message);

        void debug(String message);

        void error(String message);

        static Log of(DelayedTask task) {
            return new Log() {
                @Override public void info(String message) { task.logInfo(message); }
                @Override public void warn(String message) { task.logWarning(message); }
                @Override public void debug(String message) { task.logDebug(message); }
                @Override public void error(String message) { task.logError(message); }
            };
        }
    }

    private final Emulator emulator;
    private final String emulatorNumber;
    private final String profileName;
    private final Log log;
    private final LongConsumer sleep;
    private final Runnable checkPreemption;
    private int polls;

    EmulatorStartup(Emulator emulator, String emulatorNumber, String profileName, Log log,
            LongConsumer sleep, Runnable checkPreemption) {
        this.emulator = emulator;
        this.emulatorNumber = emulatorNumber;
        this.profileName = profileName;
        this.log = log;
        this.sleep = sleep;
        this.checkPreemption = checkPreemption;
    }

    /**
     * Returns once the emulator reports running.
     *
     * @throws ProfileCooldownException after the last launch window expired
     */
    void ensureRunning() {
        boolean running = awaitRunning(emulator::isRunning, this::launch, this::forceCloseStuck,
                this::waitForStart, checkPreemption);
        if (!running) {
            deferStart();
        }
    }

    private void launch(int launch) {
        polls = 0;
        if (launch == 1) {
            log.info("Emulator not found. Attempting to start it...");
        } else {
            log.warn("Emulator still not running; launching it again (" + launch + "/"
                    + StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES + ").");
        }
        emulator.launch();
    }

    private void waitForStart() {
        if (polls++ == 0) {
            log.info("Waiting 10 seconds before checking again.");
        } else {
            log.debug("Emulator not running yet; check " + polls + "/"
                    + StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS + " for this launch.");
        }
        sleep.accept(StartupRecoveryPolicy.EMULATOR_LAUNCH_POLL_MS);
    }

    private void forceCloseStuck() {
        log.warn("Emulator " + emulatorNumber + " is not running " + launchWindowMinutes()
                + " minutes after launch; emulator state=" + reportedState() + ". Force-closing its process.");
        if (!emulator.forceClose()) {
            log.warn("Emulator " + emulatorNumber + " process could not be force-closed; launching anyway.");
        }
    }

    private void deferStart() {
        LocalDateTime retryAt = retryAt(LocalDateTime.now());
        String state = reportedState();
        log.error("Emulator " + emulatorNumber + " did not start for profile=" + profileName
                + " after " + StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES + " launches of "
                + launchWindowMinutes() + " minutes each and a forced close; emulator state=" + state
                + ". Yielding the emulator slot until " + retryAt + ".");
        throw new ProfileCooldownException("Emulator did not start", retryAt, new ActionRequiredContext(
                "startup.emulator-not-starting",
                "Emulator did not start",
                "Emulator reports running after a launch",
                "Not running after " + StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES
                        + " launches; emulator state=" + state,
                "Launched, waited, force-closed the emulator process, launched again",
                "Yield the emulator slot and retry at " + retryAt));
    }

    private String reportedState() {
        String state = emulator.reportedState();
        return state == null || state.isBlank() ? "none reported" : state;
    }

    static LocalDateTime retryAt(LocalDateTime now) {
        return now.plus(StartupRecoveryPolicy.EMULATOR_START_COOLDOWN);
    }

    private static long launchWindowMinutes() {
        return StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS * StartupRecoveryPolicy.EMULATOR_LAUNCH_POLL_MS / 60_000;
    }

    /**
     * Launches once, then only polls. A launch that does not produce a running emulator
     * within {@link StartupRecoveryPolicy#EMULATOR_LAUNCH_POLLS} polls is followed by a
     * forced close and one more launch.
     *
     * @return true once running; false after the last launch window expired
     */
    static boolean awaitRunning(BooleanSupplier isRunning, IntConsumer launch,
            Runnable forceClose, Runnable pollDelay, Runnable checkPreemption) {
        int launches = 0;
        int polls = 0;
        while (true) {
            checkPreemption.run();
            boolean running = isRunning.getAsBoolean();
            checkPreemption.run();
            if (running) {
                return true;
            }
            if (launches == 0 || polls >= StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS) {
                if (launches >= StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES) {
                    return false;
                }
                if (launches > 0) {
                    forceClose.run();
                    checkPreemption.run();
                }
                launch.accept(++launches);
                polls = 0;
                checkPreemption.run();
            }
            pollDelay.run();
            polls++;
        }
    }
}
