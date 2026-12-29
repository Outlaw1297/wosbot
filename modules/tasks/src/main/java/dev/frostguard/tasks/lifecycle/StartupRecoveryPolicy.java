package dev.frostguard.tasks.lifecycle;

import java.time.Duration;

final class StartupRecoveryPolicy {

    static final int MAX_UNKNOWN_BLOCKER_BACK_ATTEMPTS = 1;
    static final Duration UNKNOWN_BLOCKER_COOLDOWN = Duration.ofMinutes(15);
    static final Duration PLAY_STORE_REDIRECT_COOLDOWN = Duration.ofHours(1);
    static final Duration UPDATE_FOLLOW_UP_COOLDOWN = Duration.ofMinutes(15);
    /** Chief Profile blocked by an overlay or unreadable OCR; yield the slot briefly. */
    static final Duration CHARACTER_VERIFY_COOLDOWN = Duration.ofMinutes(5);
    static final int CHARACTER_VERIFY_ATTEMPTS = 3;
    /** Same-named characters on one login can each cost one switch before the right ID is found. */
    static final int MAX_CHARACTER_SWITCHES = 3;
    static final Duration CHARACTER_NOT_FOUND_COOLDOWN = Duration.ofMinutes(15);
    /**
     * Healthy MuMu boots on the reference PC reported running 11-47 s after one launch
     * (17 Dec 2026). Resending the launch every poll did nothing while MuMu stayed in
     * {@code stopping} for 11 hours, so one launch gets this whole window.
     */
    static final int EMULATOR_LAUNCH_POLLS = 18;
    static final long EMULATOR_LAUNCH_POLL_MS = 10_000;
    /** The second launch follows a forced close of the instance's process. */
    static final int MAX_EMULATOR_LAUNCHES = 2;
    static final Duration EMULATOR_START_COOLDOWN = Duration.ofMinutes(15);
    /** ADB can answer before the package manager lists installed apps on a fresh boot. */
    static final int GAME_INSTALL_CHECKS = 7;
    static final long GAME_INSTALL_RECHECK_MS = 5_000;
    static final Duration GAME_MISSING_COOLDOWN = Duration.ofMinutes(15);
    /** Game relaunches per Initialize when the game has left the screen during startup. */
    static final int MAX_GAME_RELAUNCHES = 2;

    private StartupRecoveryPolicy() {
    }

    static UnknownBlockerAction forUnknownBlocker(boolean gameForeground, int completedBackAttempts) {
        return gameForeground && completedBackAttempts < MAX_UNKNOWN_BLOCKER_BACK_ATTEMPTS
                ? UnknownBlockerAction.TRY_GAME_BACK
                : UnknownBlockerAction.COOLDOWN_AND_RELEASE_SLOT;
    }

    /**
     * A recognized launcher or a game that no longer owns the foreground window both mean
     * waiting cannot bring the home screen back; only a new launch can.
     */
    static boolean shouldRelaunchGame(boolean launcherVisible, boolean gameForeground, int completedRelaunches) {
        return completedRelaunches < MAX_GAME_RELAUNCHES && (launcherVisible || !gameForeground);
    }

    enum UnknownBlockerAction {
        TRY_GAME_BACK,
        COOLDOWN_AND_RELEASE_SLOT
    }
}
