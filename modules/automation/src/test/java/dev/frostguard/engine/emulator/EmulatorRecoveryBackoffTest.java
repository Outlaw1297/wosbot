package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

import org.junit.jupiter.api.Test;

class EmulatorRecoveryBackoffTest {

    private static final Instant START = Instant.parse("2026-12-18T01:35:00Z");

    @Test
    void pausesRecoveryAfterThreeFailedRestartsInARow() {
        MutableClock clock = new MutableClock(START);
        EmulatorRecoveryBackoff backoff = new EmulatorRecoveryBackoff(clock);

        assertEquals(Optional.empty(), backoff.failed("1"));
        assertEquals(Optional.empty(), backoff.failed("1"));
        assertEquals(Optional.empty(), backoff.pausedUntil("1"));

        Optional<Instant> pause = backoff.failed("1");
        assertEquals(Optional.of(START.plus(EmulatorRecoveryBackoff.PAUSE)), pause);
        assertEquals(pause, backoff.pausedUntil("1"));
        assertEquals(Optional.empty(), backoff.pausedUntil("2"), "other instances keep recovering");
    }

    @Test
    void oneMoreFailureAfterThePausePausesAgain() {
        MutableClock clock = new MutableClock(START);
        EmulatorRecoveryBackoff backoff = new EmulatorRecoveryBackoff(clock);
        backoff.failed("1");
        backoff.failed("1");
        backoff.failed("1");

        clock.now = START.plus(EmulatorRecoveryBackoff.PAUSE);
        assertEquals(Optional.empty(), backoff.pausedUntil("1"), "the pause has ended, so one restart is allowed");

        Optional<Instant> again = backoff.failed("1");
        assertEquals(Optional.of(clock.now.plus(EmulatorRecoveryBackoff.PAUSE)), again);
    }

    @Test
    void successClearsFailuresAndPause() {
        MutableClock clock = new MutableClock(START);
        EmulatorRecoveryBackoff backoff = new EmulatorRecoveryBackoff(clock);
        backoff.failed("1");
        backoff.failed("1");
        backoff.failed("1");

        backoff.succeeded("1");

        assertEquals(Optional.empty(), backoff.pausedUntil("1"));
        assertEquals(0, backoff.failureCount("1"));
        assertEquals(Optional.empty(), backoff.failed("1"));
        assertTrue(backoff.failureCount("1") == 1);
    }

    private static final class MutableClock extends Clock {
        Instant now;

        MutableClock(Instant now) {
            this.now = now;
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
