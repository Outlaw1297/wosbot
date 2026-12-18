package dev.frostguard.tasks.lifecycle;

import dev.frostguard.engine.error.ProfileCooldownException;
import dev.frostguard.engine.error.StopExecutionException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EmulatorStartupTest {

    @Test
    void cancellationAfterStateProbePreventsLaunch() {
        AtomicInteger checks = new AtomicInteger();
        AtomicBoolean launched = new AtomicBoolean();

        assertThrows(StopExecutionException.class, () -> EmulatorStartup.awaitRunning(
                () -> false,
                launch -> launched.set(true),
                () -> { },
                () -> { },
                () -> {
                    if (checks.incrementAndGet() == 2) {
                        throw new StopExecutionException("cancelled");
                    }
                }));

        assertFalse(launched.get());
    }

    @Test
    void cancellationAfterLaunchPreventsRetryDelay() {
        AtomicInteger checks = new AtomicInteger();
        AtomicBoolean launched = new AtomicBoolean();
        AtomicBoolean waited = new AtomicBoolean();

        assertThrows(StopExecutionException.class, () -> EmulatorStartup.awaitRunning(
                () -> false,
                launch -> launched.set(true),
                () -> { },
                () -> waited.set(true),
                () -> {
                    if (checks.incrementAndGet() == 3) {
                        throw new StopExecutionException("cancelled");
                    }
                }));

        assertTrue(launched.get());
        assertFalse(waited.get());
    }

    @Test
    void launchesOnceAndOnlyPollsWhileTheEmulatorBoots() {
        AtomicInteger probes = new AtomicInteger();
        List<String> events = new ArrayList<>();

        boolean running = EmulatorStartup.awaitRunning(
                () -> probes.incrementAndGet() > 5,
                launch -> events.add("launch" + launch),
                () -> events.add("force-close"),
                () -> events.add("poll"),
                () -> { });

        assertTrue(running);
        assertEquals(List.of("launch1", "poll", "poll", "poll", "poll", "poll"), events);
    }

    /**
     * 17-18 Dec 2026: MuMu stayed in {@code stopping} and ignored every launch_player.
     * The old loop sent 3,149 launches in 11 hours and never ended.
     */
    @Test
    void forceClosesOnceThenGivesUpWhenTheEmulatorNeverStarts() {
        List<String> events = new ArrayList<>();

        boolean running = EmulatorStartup.awaitRunning(
                () -> false,
                launch -> events.add("launch" + launch),
                () -> events.add("force-close"),
                () -> events.add("poll"),
                () -> { });

        assertFalse(running);
        int window = StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS;
        assertEquals(StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES, events.stream().filter(e -> e.startsWith("launch")).count());
        assertEquals(1, events.stream().filter("force-close"::equals).count());
        assertEquals(StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES * window,
                events.stream().filter("poll"::equals).count());
        assertEquals("launch1", events.get(0));
        assertEquals(List.of("force-close", "launch2"), events.subList(window + 1, window + 3));
    }

    @Test
    void stopsAfterTheForcedCloseWhenTheSecondLaunchStarts() {
        AtomicInteger probes = new AtomicInteger();
        List<String> events = new ArrayList<>();
        int window = StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS;

        boolean running = EmulatorStartup.awaitRunning(
                () -> probes.incrementAndGet() > window + 2,
                launch -> events.add("launch" + launch),
                () -> events.add("force-close"),
                () -> { },
                () -> { });

        assertTrue(running);
        assertEquals(List.of("launch1", "force-close", "launch2"), events);
    }

    @Test
    void emulatorThatNeverStartsRetriesInitializationAfterTheCooldown() {
        LocalDateTime now = LocalDateTime.of(2026, 12, 17, 22, 18, 26);

        assertEquals(LocalDateTime.of(2026, 12, 17, 22, 33, 26), EmulatorStartup.retryAt(now));
    }

    /** The startup path shared by Initialize and Skip Tutorial, with MuMu stuck as on 18 Dec 2026. */
    @Test
    void emulatorStuckStoppingEndsInACooldownInsteadOfAnEndlessLoop() {
        FakeEmulator emulator = new FakeEmulator(Integer.MAX_VALUE, "stopping");
        List<String> errors = new ArrayList<>();
        AtomicInteger sleeps = new AtomicInteger();
        LocalDateTime before = LocalDateTime.now();

        ProfileCooldownException cooldown = assertThrows(ProfileCooldownException.class,
                () -> startup(emulator, errors, sleeps).ensureRunning());

        LocalDateTime after = LocalDateTime.now();
        assertEquals(StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES, emulator.launches);
        assertEquals(1, emulator.forceCloses);
        assertEquals(StartupRecoveryPolicy.MAX_EMULATOR_LAUNCHES * StartupRecoveryPolicy.EMULATOR_LAUNCH_POLLS,
                sleeps.get());
        assertFalse(cooldown.getRetryAt().isBefore(EmulatorStartup.retryAt(before)));
        assertFalse(cooldown.getRetryAt().isAfter(EmulatorStartup.retryAt(after)));
        assertEquals("startup.emulator-not-starting", cooldown.getActionRequiredContext().orElseThrow().signature());
        assertEquals(1, errors.size());
        assertTrue(errors.get(0).contains("emulator state=stopping"), errors.get(0));
    }

    @Test
    void healthyBootNeedsOneLaunchAndNoForcedClose() {
        FakeEmulator emulator = new FakeEmulator(4, "start_finished");
        List<String> errors = new ArrayList<>();

        startup(emulator, errors, new AtomicInteger()).ensureRunning();

        assertEquals(1, emulator.launches);
        assertEquals(0, emulator.forceCloses);
        assertTrue(errors.isEmpty());
    }

    private static EmulatorStartup startup(FakeEmulator emulator, List<String> errors, AtomicInteger sleeps) {
        EmulatorStartup.Log log = new EmulatorStartup.Log() {
            @Override public void info(String message) { }
            @Override public void warn(String message) { }
            @Override public void debug(String message) { }
            @Override public void error(String message) { errors.add(message); }
        };
        return new EmulatorStartup(emulator, "1", "profile", log, millis -> sleeps.incrementAndGet(), () -> { });
    }

    /** Reports running from the given probe on; the state is what the emulator says about itself. */
    private static final class FakeEmulator implements EmulatorStartup.Emulator {
        private final int runningFromProbe;
        private final String state;
        private int probes;
        int launches;
        int forceCloses;

        FakeEmulator(int runningFromProbe, String state) {
            this.runningFromProbe = runningFromProbe;
            this.state = state;
        }

        @Override public boolean isRunning() { return ++probes >= runningFromProbe; }
        @Override public void launch() { launches++; }
        @Override public boolean forceClose() { forceCloses++; return true; }
        @Override public String reportedState() { return state; }
    }
}
