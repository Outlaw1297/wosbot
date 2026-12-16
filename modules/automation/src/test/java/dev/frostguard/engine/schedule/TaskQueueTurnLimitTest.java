package dev.frostguard.engine.schedule;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.service.ProfileService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TaskQueueTurnLimitTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void expiredTurnSkipsTheCooldownAndReleasesTheSlotWithoutRunningIt() {
        AccountDescriptor holder = enabledProfile();
        enabledProfile();
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime soon = now.plusMinutes(1).withNano(0);
        RecordingTask cooldown = new RecordingTask(holder, soon);
        TurnLimitQueue queue = new TurnLimitQueue(holder);
        queue.enqueue(cooldown);
        queue.noteSessionStarted(now.minusHours(2));

        queue.runSchedulerTick();

        assertEquals(List.of("release"), queue.events);
        assertEquals(0, cooldown.executionCount);
        assertTrue(cooldown.getScheduled().isAfter(now.plusMinutes(2)),
                "a short cooldown waits for the next turn instead of keeping the emulator");
        assertTrue(queue.statusModel.isIdleTimeExceeded());
    }

    @Test
    void overdueTaskKeepsItsTimeWhenTheTurnEnds() {
        AccountDescriptor holder = enabledProfile();
        LocalDateTime now = LocalDateTime.now().withNano(0);
        LocalDateTime overdue = now.minusHours(9);
        RecordingTask furnace = new RecordingTask(holder, overdue);
        TurnLimitQueue queue = new TurnLimitQueue(holder);
        queue.enqueue(furnace);

        queue.deferNextTaskForTurn(10, now);

        assertEquals(overdue, furnace.getScheduled());
        assertEquals(0, furnace.executionCount);
    }

    private static AccountDescriptor enabledProfile() {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Turn limit " + UUID.randomUUID(), "turn-" + UUID.randomUUID(), true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        // The scheduler reads profiles through a one-second cache. When an earlier
        // test filled it, the profiles created here were invisible to the turn check.
        ProfileRosterCache.invalidate();
        return profile;
    }

    private static final class RecordingTask extends DelayedTask {
        private int executionCount;

        private RecordingTask(AccountDescriptor profile, LocalDateTime scheduledAt) {
            super(profile, TpDailyTaskEnum.HERO_RECRUITMENT);
            reschedule(scheduledAt);
        }

        @Override
        protected void execute() {
            executionCount++;
        }
    }

    private static final class TurnLimitQueue extends TaskQueue {
        private final List<String> events = new ArrayList<>();

        private TurnLimitQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected void acquireSlot() {
            events.add("acquire");
            markSlotAcquired();
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
            sessionReleased();
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
        }

        @Override
        protected void handleIdleTransitions() {
        }

        @Override
        protected void sleepSchedulerTick(long millis) {
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }

        private void sessionReleased() {
            noteSessionStarted(null);
        }
    }
}
