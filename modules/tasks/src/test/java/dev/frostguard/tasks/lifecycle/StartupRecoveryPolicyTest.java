package dev.frostguard.tasks.lifecycle;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StartupRecoveryPolicyTest {

    @Test
    void permitsOnlyOneForegroundGameBack() {
        assertEquals(StartupRecoveryPolicy.UnknownBlockerAction.TRY_GAME_BACK,
                StartupRecoveryPolicy.forUnknownBlocker(true, 0));
        assertEquals(StartupRecoveryPolicy.UnknownBlockerAction.COOLDOWN_AND_RELEASE_SLOT,
                StartupRecoveryPolicy.forUnknownBlocker(true, 1));
        assertEquals(StartupRecoveryPolicy.UnknownBlockerAction.COOLDOWN_AND_RELEASE_SLOT,
                StartupRecoveryPolicy.forUnknownBlocker(true, 2));
    }

    @Test
    void sendsNoRecoveryInputOutsideTheForegroundGame() {
        assertEquals(StartupRecoveryPolicy.UnknownBlockerAction.COOLDOWN_AND_RELEASE_SLOT,
                StartupRecoveryPolicy.forUnknownBlocker(false, 0));
    }

    @Test
    void relaunchesAGameThatLeftTheForegroundEvenOnAnUnrecognizedLauncher() {
        // MuMu launcher, 21 Dec 2026: Search games template missed, game not focused.
        assertTrue(StartupRecoveryPolicy.shouldRelaunchGame(false, false, 0));
        assertTrue(StartupRecoveryPolicy.shouldRelaunchGame(true, false, 0));
    }

    @Test
    void stillRelaunchesFromARecognizedLauncher() {
        assertTrue(StartupRecoveryPolicy.shouldRelaunchGame(true, true, 0));
    }

    @Test
    void keepsWaitingWhileTheGameOwnsTheForegroundOnAnUnknownScreen() {
        assertFalse(StartupRecoveryPolicy.shouldRelaunchGame(false, true, 0));
    }

    @Test
    void stopsRelaunchingAfterTheBoundSoTheCooldownCanTakeOver() {
        assertEquals(2, StartupRecoveryPolicy.MAX_GAME_RELAUNCHES);
        assertTrue(StartupRecoveryPolicy.shouldRelaunchGame(false, false, 1));
        assertFalse(StartupRecoveryPolicy.shouldRelaunchGame(false, false, 2));
        assertFalse(StartupRecoveryPolicy.shouldRelaunchGame(true, false, 2));
    }

    @Test
    void usesLongerCooldownOnlyForVerifiedPlayStoreRedirect() {
        assertEquals(Duration.ofMinutes(15), StartupRecoveryPolicy.UNKNOWN_BLOCKER_COOLDOWN);
        assertEquals(Duration.ofMinutes(15), StartupRecoveryPolicy.UPDATE_FOLLOW_UP_COOLDOWN);
        assertEquals(Duration.ofHours(1), StartupRecoveryPolicy.PLAY_STORE_REDIRECT_COOLDOWN);
        assertEquals(Duration.ofMinutes(5), StartupRecoveryPolicy.CHARACTER_VERIFY_COOLDOWN);
        assertEquals(3, StartupRecoveryPolicy.CHARACTER_VERIFY_ATTEMPTS);
    }
}
