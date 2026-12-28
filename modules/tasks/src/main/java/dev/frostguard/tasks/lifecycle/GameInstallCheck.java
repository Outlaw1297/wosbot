package dev.frostguard.tasks.lifecycle;

import java.time.LocalDateTime;
import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

import dev.frostguard.engine.error.ActionRequiredContext;
import dev.frostguard.engine.error.ProfileCooldownException;

/**
 * Confirms the game package is installed before Initialize launches it.
 *
 * <p>On 21-22 Dec 2026 one emulator reported the game missing right after boot. The
 * old stop signal left the queue running, so the next task failed and started
 * Initialize again about once a second for eleven hours.
 */
final class GameInstallCheck {

    private GameInstallCheck() {
    }

    static void ensureInstalled(BooleanSupplier installed, String emulatorNumber, EmulatorStartup.Log log,
            LongConsumer sleep, Runnable checkPreemption) {
        for (int check = 1; check <= StartupRecoveryPolicy.GAME_INSTALL_CHECKS; check++) {
            checkPreemption.run();
            if (installed.getAsBoolean()) {
                if (check > 1) {
                    log.info("Whiteout Survival was found on emulator " + emulatorNumber
                            + " at install check " + check + "/" + StartupRecoveryPolicy.GAME_INSTALL_CHECKS + ".");
                }
                return;
            }
            if (check < StartupRecoveryPolicy.GAME_INSTALL_CHECKS) {
                String retry = "Whiteout Survival was not listed on emulator " + emulatorNumber
                        + " (install check " + check + "/" + StartupRecoveryPolicy.GAME_INSTALL_CHECKS
                        + "); checking again.";
                if (check == 1) {
                    log.info(retry);
                } else {
                    log.debug(retry);
                }
                sleep.accept(StartupRecoveryPolicy.GAME_INSTALL_RECHECK_MS);
            }
        }
        LocalDateTime retryAt = retryAt(LocalDateTime.now());
        log.error("Whiteout Survival is not installed on emulator " + emulatorNumber + " after "
                + StartupRecoveryPolicy.GAME_INSTALL_CHECKS + " checks. Yielding the emulator slot until "
                + retryAt + ".");
        throw new ProfileCooldownException("Game not installed", retryAt, new ActionRequiredContext(
                "startup.game-not-installed",
                "Game not installed",
                "Whiteout Survival is listed as installed on the emulator",
                "Not listed after " + StartupRecoveryPolicy.GAME_INSTALL_CHECKS + " checks on emulator "
                        + emulatorNumber,
                "Rechecked the installed packages while the emulator settled",
                "Yield the emulator slot and retry at " + retryAt));
    }

    static LocalDateTime retryAt(LocalDateTime now) {
        return now.plus(StartupRecoveryPolicy.GAME_MISSING_COOLDOWN);
    }
}
