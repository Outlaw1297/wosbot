package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.frostguard.engine.error.TaskPreemptedException;

class MapToggleTransitionTest {

    @Test
    void returnsAfterTheInitialWaitWhenTheMapIsReady() {
        List<Long> waits = new ArrayList<>();

        assertTrue(MapToggleTransition.await(() -> true, () -> false, waits::add, () -> {}));

        assertEquals(List.of(MapToggleTransition.INITIAL_WAIT_MS), waits);
    }

    @Test
    void keepsWaitingWhileNeitherMapIsShown() {
        AtomicInteger checks = new AtomicInteger();

        assertTrue(MapToggleTransition.await(() -> checks.incrementAndGet() == 4, () -> false,
                ms -> {}, () -> {}));

        assertEquals(4, checks.get());
    }

    @Test
    void stopsWaitingWhenTheToggleTapWasIgnored() {
        List<Long> waits = new ArrayList<>();

        assertFalse(MapToggleTransition.await(() -> false, () -> true, waits::add, () -> {}));

        assertEquals(List.of(MapToggleTransition.INITIAL_WAIT_MS), waits);
    }

    @Test
    void givesUpAfterTheBoundedPolls() {
        List<Long> waits = new ArrayList<>();

        assertFalse(MapToggleTransition.await(() -> false, () -> false, waits::add, () -> {}));

        assertEquals(1 + MapToggleTransition.EXTRA_POLLS, waits.size());
    }

    @Test
    void yieldsToAPreemptionWhileWaiting() {
        var preemption = TaskPreemptedException.because("higher priority work");

        assertSame(preemption, assertThrows(TaskPreemptedException.class,
                () -> MapToggleTransition.await(() -> false, () -> false, ms -> {}, () -> {
                    throw preemption;
                })));
    }
}
