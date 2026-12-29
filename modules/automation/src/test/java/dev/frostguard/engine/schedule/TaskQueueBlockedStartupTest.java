package dev.frostguard.engine.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import dev.frostguard.api.configs.TpDailyTaskEnum;
import dev.frostguard.api.domain.AccountDescriptor;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.api.runtime.WorkspaceSession;
import dev.frostguard.engine.emulator.ProfileRosterCache;
import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.service.ProfileService;
import dev.frostguard.engine.service.ScheduleService;

/**
 * Live, 22 Dec 2026: a story scene blocked one profile's startup every 19 minutes. Its two siblings
 * on that emulator had finished their passes and waited for it from 00:31 until the morning.
 */
class TaskQueueBlockedStartupTest {

    private String emulator;
    private AccountDescriptor blockedProfile;
    private AccountDescriptor siblingProfile;
    private OfflineQueue blocked;
    private OfflineQueue sibling;

    @BeforeAll
    static void initializeTestWorkspace() {
        WorkspaceSession.initializeLayout(WorkspacePaths.current());
    }

    @BeforeEach
    void registerTwoProfilesOnOneEmulator() {
        emulator = "blocked-" + UUID.randomUUID();
        blockedProfile = enabledProfile();
        siblingProfile = enabledProfile();
        blocked = register(blockedProfile);
        sibling = register(siblingProfile);
    }

    @AfterEach
    void stopQueues() {
        blocked.stop();
        sibling.stop();
    }

    @Test
    void finishedSiblingRunsWhileABlockedProfileCoolsDown() {
        LocalDateTime retryAt = LocalDateTime.now().plusMinutes(15).truncatedTo(ChronoUnit.SECONDS);
        PlannedTask due = overdueTask(blockedProfile);
        failStartup(new ProfileCooldownException("Unknown startup blocker", retryAt), due);
        EmulatorRotations.forEmulator(emulator).finishedPass(siblingProfile.getId());

        await(() -> blocked.isPaused() && blocked.events.contains("release"));

        assertFalse(sibling.waitingForAnotherProfile(), "a sibling must not wait out the cooldown");
        assertFalse(blocked.canTakeTurn());
        assertEquals(retryAt, blocked.statusModel.getDelayUntil());
        assertEquals(0, due.runs, "no task runs on the blocked profile");
        assertTrue(due.getScheduled().isBefore(LocalDateTime.now()), "its due work stays due for the retry");
    }

    @Test
    void failedStartupGoesBehindASiblingThatStillHasDueWork() {
        failStartup(new ProfileCooldownException("Unknown startup blocker",
                LocalDateTime.now().plusMinutes(15)), overdueTask(blockedProfile));

        await(() -> blocked.isPaused() && blocked.events.contains("release"));
        ProfileRotation rotation = EmulatorRotations.forEmulator(emulator);
        await(() -> !rotation.mayTakeSlot(blockedProfile.getId(), java.util.Set.of(siblingProfile.getId())));

        assertTrue(rotation.mayTakeSlot(siblingProfile.getId(), java.util.Set.of(blockedProfile.getId())));
    }

    @Test
    void finishedSiblingRunsWhileAnUnexpectedStartupFailureWaitsForItsRetry() {
        blocked.statusModel.setIdleTimeExceeded(true);
        PlannedTask due = overdueTask(blockedProfile);
        failStartup(new IllegalStateException("simulated screen capture failure"), due);
        EmulatorRotations.forEmulator(emulator).finishedPass(siblingProfile.getId());

        await(() -> blocked.events.contains("release"));
        await(() -> !blocked.canTakeTurn());

        assertFalse(blocked.isPaused());
        assertFalse(sibling.waitingForAnotherProfile(), "a sibling must not wait for the retry");
        assertEquals(0, due.runs);
        LocalDateTime retryAt = blocked.startup.getScheduled();
        assertTrue(retryAt.isAfter(LocalDateTime.now().plusMinutes(4)), () -> "retry at " + retryAt);
        assertTrue(retryAt.isBefore(LocalDateTime.now().plusMinutes(6)), () -> "retry at " + retryAt);
    }

    @Test
    void doesNotHandTheEmulatorToASiblingInCooldown() {
        LocalDateTime retryAt = LocalDateTime.now().plusMinutes(15).truncatedTo(ChronoUnit.SECONDS);
        failStartup(new ProfileCooldownException("Unknown startup blocker", retryAt), overdueTask(blockedProfile));
        await(() -> blocked.isPaused() && blocked.events.contains("release"));
        sibling.enqueue(new PlannedTask(siblingProfile, TpDailyTaskEnum.DUMMY_TASK,
                LocalDateTime.now().plusHours(1), null));
        sibling.noteSessionStarted(LocalDateTime.now().minusMinutes(1));

        sibling.handleIdleTransitions();

        assertEquals(List.of("close", "release"), sibling.events);
        assertTrue(blocked.isPaused(), "a handoff must not cut the cooldown short");
        assertEquals(retryAt, blocked.statusModel.getDelayUntil());
    }

    private void failStartup(RuntimeException failure, PlannedTask due) {
        blocked.startup = new PlannedTask(blockedProfile, TpDailyTaskEnum.INITIALIZE,
                LocalDateTime.now().minusSeconds(1), failure);
        blocked.enqueue(blocked.startup);
        blocked.enqueue(due);
        blocked.start();
    }

    private static PlannedTask overdueTask(AccountDescriptor profile) {
        return new PlannedTask(profile, TpDailyTaskEnum.DUMMY_TASK, LocalDateTime.now().minusMinutes(10), null);
    }

    private AccountDescriptor enabledProfile() {
        AccountDescriptor profile = new AccountDescriptor(
                null, "Blocked startup " + UUID.randomUUID(), emulator, true, 40L, 30L);
        assertTrue(ProfileService.obtain().createAccount(profile));
        ProfileRosterCache.invalidate();
        return profile;
    }

    private static OfflineQueue register(AccountDescriptor profile) {
        OfflineQueue queue = new OfflineQueue(profile);
        ScheduleService.obtain().getCoordinator().registerQueue(queue);
        return queue;
    }

    private static void await(BooleanSupplier condition) {
        long deadline = System.nanoTime() + 20_000_000_000L;
        while (!condition.getAsBoolean()) {
            assertTrue(System.nanoTime() < deadline, "condition not met within 20 seconds");
            try {
                Thread.sleep(20);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError(interrupted);
            }
        }
    }

    private static final class PlannedTask extends DelayedTask {
        private final RuntimeException failure;
        private volatile int runs;

        private PlannedTask(AccountDescriptor profile, TpDailyTaskEnum type, LocalDateTime at,
                RuntimeException failure) {
            super(profile, type);
            this.failure = failure;
            reschedule(at);
        }

        /** The queue is under test, so the run skips the emulator checks around a real routine. */
        @Override
        public void run() {
            execute();
        }

        @Override
        protected void execute() {
            runs++;
            if (failure != null) {
                throw failure;
            }
        }
    }

    private static final class OfflineQueue extends TaskQueue {
        private final List<String> events = new CopyOnWriteArrayList<>();
        private PlannedTask startup;

        private OfflineQueue(AccountDescriptor profile) {
            super(profile);
        }

        @Override
        protected void acquireSlot() {
            markSlotAcquired();
        }

        @Override
        protected boolean stopBlockedGameProcess(DelayedTask task) {
            return true;
        }

        @Override
        protected void quitReleasedEmulator(DelayedTask task) {
            events.add("close");
        }

        @Override
        protected void releaseEmulatorSlotLease() {
            events.add("release");
        }

        @Override
        protected boolean otherEmulatorDemand() {
            return false;
        }

        @Override
        protected boolean closesUnownedEmulators() {
            return false;
        }
    }
}
