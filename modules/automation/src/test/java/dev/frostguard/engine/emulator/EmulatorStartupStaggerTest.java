package dev.frostguard.engine.emulator;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

class EmulatorStartupStaggerTest {

    @Test
    void waitUntilReturnsTrueWhenConditionBecomesReady() {
        AtomicInteger polls = new AtomicInteger();
        boolean ready = EmulatorController.waitUntil(
                () -> polls.incrementAndGet() >= 3,
                5_000L,
                50L,
                () -> false);
        assertTrue(ready);
        assertTrue(polls.get() >= 3);
    }

    @Test
    void waitUntilTimesOutWhenNeverReady() {
        boolean ready = EmulatorController.waitUntil(
                () -> false,
                120L,
                40L,
                () -> false);
        assertFalse(ready);
    }

    @Test
    void waitUntilStopsOnInterruptFlag() {
        AtomicBoolean interrupted = new AtomicBoolean(false);
        AtomicInteger polls = new AtomicInteger();
        Thread worker = new Thread(() -> {
            boolean ready = EmulatorController.waitUntil(
                    () -> {
                        polls.incrementAndGet();
                        return false;
                    },
                    5_000L,
                    40L,
                    interrupted::get);
            assertFalse(ready);
        });
        worker.start();
        try {
            Thread.sleep(80L);
            interrupted.set(true);
            worker.join(2_000L);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        assertFalse(worker.isAlive());
        assertTrue(polls.get() >= 1);
    }
}
