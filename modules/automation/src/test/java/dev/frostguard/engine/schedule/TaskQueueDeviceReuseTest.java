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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Live log, 2026-12-21 12:48: a profile finished its pass, closed emulator 1, and 16 seconds later
 * relaunched it for its own next task. Each relaunch took about a minute, and some never rendered.
 */
class TaskQueueDeviceReuseTest {

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @Test
    void keepsTheEmulatorWhenThisProfilesNextTaskIsSecondsAway() {
        AccountDescriptor holder = enabledProfile();
        enabledProfile();
        LocalDateTime soon = LocalDateTime.now().plusSeconds(30).withNano(0);
        RecordingTask next = new RecordingTask(holder, soon);
        ReuseQueue queue = new ReuseQueue(holder, false);
        queue.enqueue(next);
        queue.noteSessionStarted(LocalDateTime.now().minusMinutes(1));

        queue.handleIdleTransitions();

        assertEquals(List.of(), queue.events, "the emulator must stay open for work due in 30 seconds");
        assertEquals(soon, next.getScheduled(), "keeping the emulator must not move the next task");
        assertEquals(0, next.executionCount, "the task is not run before it is due");
        assertFalse(queue.statusModel.isIdleTimeExceeded(), "the visit continues until the task is due");
    }

    @Test
    void stillClosesTheEmulatorWhenTheNextTaskIsMinutesAway() {
        AccountDescriptor holder = enabledProfile();
        enabledProfile();
        LocalDateTime later = LocalDateTime.now().plusMinutes(10).withNano(0);
        RecordingTask next = new RecordingTask(holder, later);
        ReuseQueue queue = new ReuseQueue(holder, false);
        queue.enqueue(next);
        queue.noteSessionStarted(LocalDateTime.now().minusMinutes(1));

        queue.handleIdleTransitions();

        assertEquals(List.of("close", "release"), queue.events);
        assertEquals(later, next.getScheduled());
        assertEquals(0, next.executionCount);
        assertTrue(queue.statusModel.isIdleTimeExceeded());
    }

    @Test
    void releasesTheSlotForAnotherEmulatorEvenWhenTheNextTaskIsSoon() {
        AccountDescriptor holder = enabledProfile();
        enabledProfile();
        LocalDateTime soon = LocalDateTime.now().plusSeconds(30).withNano(0);
        RecordingTask next = new RecordingTask(holder, soon);
        ReuseQueue queue = new ReuseQueue(holder, true);
        queue.enqueue(next);
        queue.noteSessionStarted(LocalDateTime.now().minusMinutes(1));

        queue.handleIdleTransitions();

        assertEquals(List.of("close", "release"), queue.events);
        assertEquals(soon, next.getScheduled());
        assertEquals(0, next.executionCount);
    }

    @Test
    void dueSoonLookupIgnoresInitializeAndWorkBeyondTheHorizon() {
        AccountDescriptor peer = enabledProfile();
        LocalDateTime now = LocalDateTime.now().withNano(0);
        ReuseQueue queue = new ReuseQueue(peer, false);
        queue.enqueue(new RecordingTask(peer, TpDailyTaskEnum.INITIALIZE, now.plusSeconds(5)));
        queue.enqueue(new RecordingTask(peer, now.plusMinutes(5)));

        assertTrue(queue.peekEarliestTaskDueBy(now.plusMinutes(2)).isEmpty(),
                "an Initialize alone must not keep the emulator, or every profile would look due soon");

        LocalDateTime soon = now.plusSeconds(40);
        queue.enqueue(new RecordingTask(peer, TpDailyTaskEnum.DAILY_MISSIONS, soon));
        assertEquals(soon, queue.peekEarliestTaskDueBy(now.plusMinutes(2)).orElseThrow().scheduledAt());
    }

    private static AccountDescriptor enabledProfile() {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Device reuse " + UUID.randomUUID(), "reuse-" + UUID.randomUUID(), true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        ProfileRosterCache.invalidate();
        return profile;
    }

    private static final class RecordingTask extends DelayedTask {
        private int executionCount;

        private RecordingTask(AccountDescriptor profile, LocalDateTime scheduledAt) {
            this(profile, TpDailyTaskEnum.HERO_RECRUITMENT, scheduledAt);
        }

        private RecordingTask(AccountDescriptor profile, TpDailyTaskEnum kind, LocalDateTime scheduledAt) {
            super(profile, kind);
            reschedule(scheduledAt);
        }

        @Override
        protected void execute() {
            executionCount++;
        }
    }

    private static final class ReuseQueue extends TaskQueue {
        private final List<String> events = new ArrayList<>();
        private final boolean otherEmulatorDemand;

        private ReuseQueue(AccountDescriptor profile, boolean otherEmulatorDemand) {
            super(profile);
            this.otherEmulatorDemand = otherEmulatorDemand;
        }

        @Override
        protected void acquireSlot() {
            events.add("acquire");
            markSlotAcquired();
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
            noteSessionStarted(null);
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            events.add("close");
        }

        @Override
        protected boolean otherEmulatorDemand() {
            return otherEmulatorDemand;
        }

        @Override
        protected void sleepSchedulerTick(long millis) {
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }
    }
}
