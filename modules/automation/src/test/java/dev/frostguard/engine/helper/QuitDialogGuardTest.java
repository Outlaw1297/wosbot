package dev.frostguard.engine.helper;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

import dev.frostguard.api.domain.ImageSearchResultData;
import dev.frostguard.engine.error.QuitDialogStuckException;

class QuitDialogGuardTest {

    @Test
    void absentDialogReturnsWithoutTappingAnything() {
        AtomicInteger taps = new AtomicInteger();

        boolean dismissed = QuitDialogGuard.dismissIfPresent("dev0",
                d -> ImageSearchResultData.miss(),
                taps::incrementAndGet,
                ms -> {});

        assertFalse(dismissed);
        assertEquals(0, taps.get());
    }

    @Test
    void checksOnlyAfterTheSettleDelayNotImmediatelyAfterBack() {
        List<String> events = new ArrayList<>();

        QuitDialogGuard.dismissIfPresent("dev0",
                d -> {
                    events.add("locate");
                    return ImageSearchResultData.miss();
                },
                () -> events.add("tap"),
                ms -> events.add("sleep:" + ms));

        assertEquals(List.of("sleep:350", "locate"), events);
    }

    @Test
    void dismissesOnTheFirstAttemptWhenTheCancelTapWorks() {
        Deque<ImageSearchResultData> script = new ArrayDeque<>(List.of(
                ImageSearchResultData.hit(100, 100, 0.95),
                ImageSearchResultData.miss()));
        AtomicInteger taps = new AtomicInteger();

        boolean dismissed = assertDoesNotThrow(() -> QuitDialogGuard.dismissIfPresent("dev0",
                d -> script.poll(), taps::incrementAndGet, ms -> {}));

        assertTrue(dismissed);
        assertEquals(1, taps.get());
    }

    @Test
    void takesTheSecondAttemptWhenTheFirstCancelTapMisses() {
        AtomicInteger taps = new AtomicInteger();

        boolean dismissed = assertDoesNotThrow(() -> QuitDialogGuard.dismissIfPresent("dev0",
                d -> taps.get() < 2 ? ImageSearchResultData.hit(100, 100, 0.95) : ImageSearchResultData.miss(),
                taps::incrementAndGet, ms -> {}));

        assertTrue(dismissed);
        assertEquals(2, taps.get());
    }

    @Test
    void waitsForASlowCloseInsteadOfTappingCancelAgain() {
        Deque<ImageSearchResultData> script = new ArrayDeque<>(List.of(
                ImageSearchResultData.hit(100, 100, 0.95),
                ImageSearchResultData.hit(100, 100, 0.95),
                ImageSearchResultData.hit(100, 100, 0.95),
                ImageSearchResultData.hit(100, 100, 0.95),
                ImageSearchResultData.miss()));
        AtomicInteger taps = new AtomicInteger();

        boolean dismissed = assertDoesNotThrow(() -> QuitDialogGuard.dismissIfPresent("dev0",
                d -> script.poll(), taps::incrementAndGet, ms -> {}));

        assertTrue(dismissed);
        assertEquals(1, taps.get());
    }

    @Test
    void persistentFailureThrowsInsteadOfReturningSilently() {
        AtomicInteger taps = new AtomicInteger();

        QuitDialogStuckException ex = assertThrows(QuitDialogStuckException.class, () ->
                QuitDialogGuard.dismissIfPresent("dev0",
                        d -> ImageSearchResultData.hit(100, 100, 0.95),
                        taps::incrementAndGet, ms -> {}));

        assertEquals(2, taps.get());
        assertEquals(2, ex.getAttemptsMade());
        assertTrue(ex.getMessage().contains("dev0"));
    }

    @Test
    void interruptionMidGuardAbortsInsteadOfContinuingTapsBlind() {
        AtomicInteger taps = new AtomicInteger();

        assertThrows(CancellationException.class, () ->
                QuitDialogGuard.dismissIfPresent("dev0",
                        d -> ImageSearchResultData.hit(100, 100, 0.95),
                        taps::incrementAndGet,
                        ms -> {
                            throw new CancellationException("interrupted");
                        }));

        assertEquals(0, taps.get());
    }
}
