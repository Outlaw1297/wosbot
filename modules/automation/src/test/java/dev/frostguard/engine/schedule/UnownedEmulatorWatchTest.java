package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class UnownedEmulatorWatchTest {

    @Test
    void aSlottedEmulatorIsLeftRunning() {
        UnownedEmulatorWatch watch = new UnownedEmulatorWatch();

        assertTrue(watch.selectForClose(Set.of("18"), Set.of("18"), 10_000L, 60_000L).isEmpty());
    }

    @Test
    void anUnownedEmulatorClosesAfterTheIdleLimit() {
        UnownedEmulatorWatch watch = new UnownedEmulatorWatch();

        assertTrue(watch.selectForClose(Set.of("18"), Set.of(), 0L, 60_000L).isEmpty());
        assertEquals(List.of("18"), watch.selectForClose(Set.of("18"), Set.of(), 60_000L, 60_000L));
    }

    @Test
    void takingTheSlotClearsTheIdleClock() {
        UnownedEmulatorWatch watch = new UnownedEmulatorWatch();
        watch.selectForClose(Set.of("18"), Set.of(), 0L, 60_000L);

        assertTrue(watch.selectForClose(Set.of("18"), Set.of("18"), 120_000L, 60_000L).isEmpty());
        assertTrue(watch.selectForClose(Set.of("18"), Set.of(), 120_000L, 60_000L).isEmpty());
    }

    @Test
    void overCapacityClosesUnownedImmediately() {
        UnownedEmulatorWatch watch = new UnownedEmulatorWatch();

        List<String> close = watch.selectForClose(
                Set.of("1", "2", "3", "4", "5", "6"),
                Set.of("1", "2", "3", "4", "5"),
                Set.of(),
                5_000L,
                60_000L,
                5);

        assertEquals(List.of("6"), close);
    }

    @Test
    void reservedHandoffIsNotClosedForOverCapacity() {
        UnownedEmulatorWatch watch = new UnownedEmulatorWatch();

        List<String> close = watch.selectForClose(
                Set.of("1", "2", "3", "4", "5", "6"),
                Set.of("1", "2", "3", "4", "5"),
                Set.of("6"),
                5_000L,
                60_000L,
                5);

        assertTrue(close.isEmpty());
    }
}
