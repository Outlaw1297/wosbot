package dev.frostguard.tasks.events;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.helper.NavigationHelper.EventMenuOpenResult;
import dev.frostguard.vision.convert.GameTimeUtils;

class MercenaryEventVisitTest {

    @BeforeAll
    static void createTestWorkspace() throws IOException {
        Files.createDirectories(WorkspacePaths.current().root());
    }

    @Test
    void absentTabWaitsUntilTheDailyResetWithoutPausing() {
        TestRoutine routine = new TestRoutine();

        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);

        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.warnings.isEmpty());
        assertTrue(routine.infos.get(0).contains("not active"));
        assertTrue(routine.infos.get(0).contains("after scrolling"));
        assertTrue(routine.infos.get(0).contains("Next check at "));
        assertEquals(0, routine.snapshots);

        routine.respondToMenu(EventMenuOpenResult.REACHED);
        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);
        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void closedEventsPanelRetriesWithoutTreatingTheEventAsInactive() {
        TestRoutine routine = new TestRoutine();

        routine.respondToMenu(EventMenuOpenResult.PANEL_CLOSED);
        routine.respondToMenu(EventMenuOpenResult.PANEL_CLOSED);
        routine.respondToMenu(EventMenuOpenResult.TAB_ABSENT);

        assertEquals(2, routine.warnings.size());
        assertTrue(routine.warnings.get(0).contains("Events panel did not open"));
        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.infos.get(0).contains("not active"));
    }

    @Test
    void incompleteStripSearchRetriesOnceThenWaitsForTheReset() {
        TestRoutine routine = new TestRoutine();

        routine.respondToMenu(EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertTrue(routine.scheduledAt.isAfter(LocalDateTime.now().plusMinutes(4)));
        assertTrue(routine.scheduledAt.isBefore(LocalDateTime.now().plusMinutes(6)));
        assertTrue(routine.warnings.get(0).contains("incomplete"));
        assertEquals(1, routine.snapshots);

        routine.respondToMenu(EventMenuOpenResult.SEARCH_INCOMPLETE);
        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.warnings.get(1).contains("Next visit at "));
    }

    @Test
    void absentHuntControlsStayUnconfirmedAndDoNotWaitForTheReset() {
        TestRoutine routine = new TestRoutine();

        routine.respondToOpenedScreen(false);

        assertTrue(routine.scheduledAt.isAfter(LocalDateTime.now().plusMinutes(4)));
        assertTrue(routine.scheduledAt.isBefore(LocalDateTime.now().plusMinutes(6)));
        assertTrue(routine.warnings.get(0).contains("completion is not confirmed"));
        assertTrue(routine.warnings.get(0).contains("snapshot="));
        assertFalse(routine.warnings.get(0).contains("Mercenary hunt completed"));
        assertEquals(1, routine.snapshots);
    }

    @Test
    void completedChallengeWaitsUntilTheDailyReset() {
        TestRoutine routine = new TestRoutine();
        routine.completionText = "Challenge at Difficulty Fearless Initiation-Insane completed";

        routine.respondToOpenedScreen(false);

        assertEquals(GameTimeUtils.dailyResetTime(), routine.scheduledAt);
        assertTrue(routine.infos.get(0).contains("Mercenary hunt completed"));
        assertTrue(routine.warnings.isEmpty());
        assertEquals(0, routine.snapshots);
    }

    @Test
    void announcedEventIsVisitedAgainWhenItStarts() {
        TestRoutine routine = new TestRoutine();
        routine.startLabel = "Event Coming Soon";
        routine.startTimer = Duration.ofHours(13).plusMinutes(24);
        LocalDateTime before = LocalDateTime.now();

        assertTrue(routine.waitForAnnouncedStart());

        LocalDateTime expected = before.plusHours(13).plusMinutes(25);
        assertFalse(routine.scheduledAt.isBefore(expected));
        assertTrue(routine.scheduledAt.isBefore(expected.plusMinutes(1)));
        assertTrue(routine.warnings.isEmpty());
    }

    @Test
    void unreadableStartCountdownStaysAShortRetry() {
        TestRoutine routine = new TestRoutine();
        routine.startLabel = "Event Coming Soon";

        assertTrue(routine.waitForAnnouncedStart());

        assertTrue(routine.scheduledAt.isBefore(LocalDateTime.now().plusMinutes(6)));
        assertTrue(routine.warnings.get(0).contains("could not be read"));
        assertEquals(1, routine.snapshots);
    }

    @Test
    void runningEventIsNotHeldBackByItsOwnTimer() {
        TestRoutine routine = new TestRoutine();
        routine.startTimer = Duration.ofHours(6);

        assertFalse(routine.waitForAnnouncedStart());
        assertNull(routine.scheduledAt);
    }

    private static final class TestRoutine extends MercenaryEventRoutine {
        private final List<String> warnings = new ArrayList<>();
        private final List<String> infos = new ArrayList<>();
        private LocalDateTime scheduledAt;
        private int snapshots;
        private String startLabel;
        private String completionText;
        private Duration startTimer;

        private TestRoutine() {
            super(new AccountDescriptor(1L, "Test", "1", true, 1L, 30L), TpDailyTaskEnum.MERCENARY_EVENT);
        }

        @Override
        String readCompletionText() {
            return completionText;
        }

        @Override
        String readStartLabel() {
            return startLabel;
        }

        @Override
        Duration readStartTimer() {
            return startTimer;
        }

        @Override
        String diagnosticSnapshot(String type) {
            snapshots++;
            return "snapshot=test";
        }

        @Override
        public void reschedule(LocalDateTime rescheduledTime) {
            scheduledAt = rescheduledTime;
        }

        @Override
        public void logWarning(String message) {
            warnings.add(message);
        }

        @Override
        public void logInfo(String message) {
            infos.add(message);
        }

        @Override
        public void logError(String message, Throwable exception) {
            warnings.add(message);
        }
    }
}
