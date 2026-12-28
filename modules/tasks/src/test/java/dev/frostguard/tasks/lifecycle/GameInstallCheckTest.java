package dev.frostguard.tasks.lifecycle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import org.junit.jupiter.api.Test;

import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.error.StopExecutionException;

class GameInstallCheckTest {

    private static final EmulatorStartup.Log SILENT = new EmulatorStartup.Log() {
        @Override public void info(String message) { }
        @Override public void warn(String message) { }
        @Override public void debug(String message) { }
        @Override public void error(String message) { }
    };

    @Test
    void installedGameContinuesWithoutWaiting() {
        AtomicLong waited = new AtomicLong();

        GameInstallCheck.ensureInstalled(() -> true, "4", SILENT, waited::addAndGet, () -> { });

        assertEquals(0, waited.get());
    }

    @Test
    void gameListedAfterTheEmulatorSettlesContinuesStartup() {
        AtomicInteger checks = new AtomicInteger();
        AtomicLong waited = new AtomicLong();

        GameInstallCheck.ensureInstalled(() -> checks.incrementAndGet() == 3, "4", SILENT,
                waited::addAndGet, () -> { });

        assertEquals(3, checks.get());
        assertEquals(2 * StartupRecoveryPolicy.GAME_INSTALL_RECHECK_MS, waited.get());
    }

    @Test
    void missingGamePausesTheProfileAfterTheRechecks() {
        AtomicInteger checks = new AtomicInteger();
        AtomicLong waited = new AtomicLong();
        LocalDateTime before = LocalDateTime.now();

        ProfileCooldownException cooldown = assertThrows(ProfileCooldownException.class,
                () -> GameInstallCheck.ensureInstalled(() -> {
                    checks.incrementAndGet();
                    return false;
                }, "4", SILENT, waited::addAndGet, () -> { }));

        assertEquals(StartupRecoveryPolicy.GAME_INSTALL_CHECKS, checks.get());
        assertEquals(30_000, waited.get());
        assertFalse(cooldown.getRetryAt().isBefore(before.plus(Duration.ofMinutes(15))));
        assertTrue(cooldown.getRetryAt().isBefore(LocalDateTime.now().plusMinutes(16)));
        assertEquals("startup.game-not-installed",
                cooldown.getActionRequiredContext().orElseThrow().signature());
    }

    @Test
    void cancellationStopsTheRechecks() {
        AtomicInteger checks = new AtomicInteger();

        assertThrows(StopExecutionException.class, () -> GameInstallCheck.ensureInstalled(() -> {
            checks.incrementAndGet();
            return false;
        }, "4", SILENT, millis -> { }, () -> {
            if (checks.get() == 1) {
                throw new StopExecutionException("cancelled");
            }
        }));

        assertEquals(1, checks.get());
    }
}
