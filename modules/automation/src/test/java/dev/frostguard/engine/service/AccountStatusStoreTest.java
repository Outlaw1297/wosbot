package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AccountStatusStoreTest {

    @TempDir
    Path directory;

    private final MovableClock clock = new MovableClock();

    @Test
    void staminaComesBackWithTheRegenerationWhileClosed() {
        StaminaService before = startStamina();
        before.setStamina(1L, 100);
        before.subtractStamina(1L, 20);
        before.setStamina(2L, 190);
        before.setStamina(3L, 1500);

        clock.pass(Duration.ofHours(1));
        StaminaService after = startStamina();

        assertEquals(92, after.findCurrentStamina(1L).orElseThrow());
        assertEquals(200, after.getCurrentStamina(2L));
        assertEquals(1500, after.getCurrentStamina(3L));
    }

    @Test
    void restoredStaminaIsReadAgainBeforeUse() {
        startStamina().setStamina(1L, 50);
        clock.pass(Duration.ofMinutes(1));

        StaminaService after = startStamina();
        assertTrue(after.requiresUpdate(1L));
        after.subtractStamina(1L, 10);
        assertTrue(after.requiresUpdate(1L));

        after.setStamina(1L, 45);
        assertFalse(after.requiresUpdate(1L));
    }

    @Test
    void staminaThatWasNeverReadIsNotSaved() {
        startStamina().addStamina(1L, 30);
        assertTrue(startStamina().findCurrentStamina(1L).isEmpty());
        assertEquals(0, startStamina().getCurrentStamina(1L));
    }

    @Test
    void shieldsComeBackUntilTheyExpireOrAreCleared() {
        CityShieldService before = startShields();
        before.recordActive(1L, Duration.ofHours(8));
        before.recordActive(2L, Duration.ofHours(1));
        before.recordActive(3L, Duration.ofHours(8));
        before.clear(3L);

        clock.pass(Duration.ofHours(2));
        CityShieldService after = startShields();

        assertEquals(Duration.ofHours(6), after.remaining(1L));
        assertFalse(after.isShielded(2L));
        assertFalse(after.isShielded(3L));
        assertEquals(1, store().shields().size());
    }

    @Test
    void aDeletedAccountLeavesNothingBehind() {
        AccountStatusStore store = store();
        StaminaService stamina = new StaminaService(clock);
        stamina.attach(store);
        stamina.setStamina(1L, 50);
        store.saveShield(1L, clock.instant().plusSeconds(3600));

        stamina.forget(1L);

        assertTrue(store().stamina().isEmpty());
        assertTrue(store().shields().isEmpty());
    }

    @Test
    void damagedEntriesAreSkipped() throws IOException {
        long now = clock.millis();
        Files.writeString(file(), "stamina.1=abc\nstamina.x=5," + now + "," + now + "\nstamina.2=5\n"
                + "stamina.3=70," + now + "," + now + "\nshield.4=soon\n");

        AccountStatusStore store = store();
        assertEquals(1, store.stamina().size());
        assertEquals(70, store.stamina().get(3L).level());
        assertTrue(store.shields().isEmpty());
    }

    private Path file() {
        return directory.resolve(AccountStatusStore.FILE_NAME);
    }

    private AccountStatusStore store() {
        return new AccountStatusStore(file());
    }

    private StaminaService startStamina() {
        StaminaService service = new StaminaService(clock);
        service.attach(store());
        return service;
    }

    private CityShieldService startShields() {
        CityShieldService service = new CityShieldService(clock);
        service.attach(store());
        return service;
    }

    private static final class MovableClock extends Clock {
        private Instant now = Instant.parse("2026-12-31T02:00:00Z");

        private void pass(Duration by) {
            now = now.plus(by);
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
