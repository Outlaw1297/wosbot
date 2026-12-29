package dev.frostguard.engine.emulator.instance;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledOnOs;
import org.junit.jupiter.api.condition.OS;
import org.junit.jupiter.api.io.TempDir;

class MuMuFreezeRecorderTest {

    private static final String BOTH_INSTANCES = """
            MuMuNxDevice.exe 42460 "C:\\x\\MuMuNxDevice.exe" -v 1 --vm MuMuPlayerGlobal-15.0-1
            MuMuNxDevice.exe 360092 "C:\\x\\MuMuNxDevice.exe" --vm MuMuPlayerGlobal-15.0-0
            """;

    @TempDir
    Path temp;
    private Path muMu;
    private Path recordings;
    private final TickingClock clock = new TickingClock();
    private final List<Long> dumped = Collections.synchronizedList(new ArrayList<>());
    private MuMuFreezeRecorder recorder;

    @BeforeEach
    void installFakeMuMu() throws IOException {
        muMu = temp.resolve("MuMuPlayer");
        recordings = temp.resolve("logs").resolve("emulator-freeze");
        for (String instance : List.of("0", "1")) {
            Path logs = muMu.resolve("vms/MuMuPlayerGlobal-15.0-" + instance + "/logs");
            log(logs.resolve("shell.log"), "shell now " + instance, 3);
            log(logs.resolve("shell.log.1"), "shell before " + instance, 2);
            log(logs.resolve("shell.log.2"), "shell long ago " + instance, 1);
            log(logs.resolve("VBox.log"), "vbox " + instance, 3);
            log(logs.resolve("unrelated.txt"), "unrelated", 3);
            Path graphics = muMu.resolve("nx_device/15.0/device/graphics_log");
            log(graphics.resolve("log.MuMuPlayerGlobal-15.0-" + instance + ".txt"), "graphics now " + instance, 3);
            log(graphics.resolve("log.MuMuPlayerGlobal-15.0-" + instance + ".1.txt"), "graphics before " + instance, 2);
        }
        recorder = recorder((pid, target) -> {
            dumped.add(pid);
            Files.writeString(target, "stacks of " + pid);
        });
    }

    @Test
    void keepsTheStacksAndNewestLogsOfOnlyTheFrozenInstance() throws IOException {
        recorder.launched("1");
        clock.advance(Duration.ofSeconds(66));

        Path folder = recorder.record("1", "3 screenshots timed out").orElseThrow();

        assertEquals(List.of(42460L), dumped);
        assertEquals(List.of("VBox.log", "graphics-log.MuMuPlayerGlobal-15.0-1.1.txt",
                "graphics-log.MuMuPlayerGlobal-15.0-1.txt", "process-42460.dmp", "shell.log", "shell.log.1",
                "summary.txt"), names(folder));
        assertEquals("shell now 1", Files.readString(folder.resolve("shell.log")));
        assertEquals("graphics now 1", Files.readString(folder.resolve("graphics-log.MuMuPlayerGlobal-15.0-1.txt")));
        String summary = Files.readString(folder.resolve("summary.txt"));
        assertTrue(summary.contains("(66 seconds earlier)"), summary);
        assertTrue(summary.contains("reason: 3 screenshots timed out"), summary);
        assertTrue(summary.contains("MuMu logs copied: 5"), summary);
    }

    @Test
    void recordsOncePerLaunch() {
        recorder.launched("1");
        assertTrue(recorder.record("1", "first").isPresent());
        assertEquals(Optional.empty(), recorder.record("1", "same freeze again"));
        assertTrue(recorder.record("0", "other instance").isPresent());

        recorder.launched("1");
        assertTrue(recorder.record("1", "next launch").isPresent());

        assertEquals(List.of(42460L, 360092L, 42460L), dumped);
    }

    @Test
    void aFailedDumpStillKeepsTheLogsAndSaysWhy() throws IOException {
        MuMuFreezeRecorder failing = recorder((pid, target) -> {
            throw new IOException("access denied");
        });

        Path folder = failing.record("1", "frozen").orElseThrow();

        assertTrue(Files.exists(folder.resolve("shell.log")));
        String summary = Files.readString(folder.resolve("summary.txt"));
        assertTrue(summary.contains("thread stacks of 42460: access denied"), summary);
        assertTrue(summary.contains("launched at: before this Frostguard session"), summary);
    }

    @Test
    void anUnusableRecordingFolderNeverStopsTheRecovery() throws IOException {
        Files.createDirectories(recordings.getParent());
        Files.writeString(recordings, "a file where the folder should be");

        assertEquals(Optional.empty(), recorder.record("1", "frozen"));
    }

    @Test
    void keepsTheNewestRecordingsAndNothingElseIsDeleted() throws IOException {
        Files.createDirectories(recordings.resolve("my-notes"));
        for (int i = 0; i < MuMuFreezeRecorder.RECORDINGS_KEPT + 2; i++) {
            recorder.launched("1");
            clock.advance(Duration.ofMinutes(1));
            recorder.record("1", "freeze " + i);
        }

        List<String> left = names(recordings);
        assertEquals(MuMuFreezeRecorder.RECORDINGS_KEPT + 1, left.size());
        assertTrue(left.contains("my-notes"));
        assertTrue(Files.readString(recordings.resolve(left.get(0)).resolve("summary.txt")).contains("freeze 2"));
    }

    @Test
    void aCloseWaitsForARunningRecording() throws Exception {
        CountDownLatch dumping = new CountDownLatch(1);
        CountDownLatch finishDump = new CountDownLatch(1);
        List<String> events = Collections.synchronizedList(new ArrayList<>());
        MuMuFreezeRecorder slow = recorder((pid, target) -> {
            dumping.countDown();
            finishDump.await();
            events.add("dumped");
        });
        Thread recording = Thread.ofPlatform().start(() -> slow.record("1", "frozen"));
        dumping.await();
        Thread closing = Thread.ofPlatform().start(() -> {
            slow.awaitRecording();
            events.add("closed");
        });

        assertTimeoutPreemptively(Duration.ofSeconds(10), () -> {
            while (closing.getState() != Thread.State.BLOCKED) {
                Thread.onSpinWait();
            }
            finishDump.countDown();
            recording.join();
            closing.join();
        });

        assertEquals(List.of("dumped", "closed"), events);
    }

    /** The dump comes from another process, as it does for MuMu. */
    @Test
    @EnabledOnOs(OS.WINDOWS)
    void writesAReadableWindowsDump() throws Exception {
        Path target = temp.resolve("it's a dump.dmp");

        WindowsThreadDump.write(ProcessHandle.current().pid(), target);

        try (var in = Files.newInputStream(target)) {
            assertArrayEquals("MDMP".getBytes(), in.readNBytes(4));
        }
    }

    private MuMuFreezeRecorder recorder(MuMuFreezeRecorder.Dumper dumper) {
        return new MuMuFreezeRecorder(muMu, () -> recordings,
                new MuMuInstanceProcesses(() -> Optional.of(BOTH_INSTANCES)), dumper, clock);
    }

    private static void log(Path file, String text, int hour) throws IOException {
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
        Files.setLastModifiedTime(file, FileTime.from(Instant.parse("2026-12-26T0" + hour + ":00:00Z")));
    }

    private static List<String> names(Path folder) throws IOException {
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.map(entry -> entry.getFileName().toString()).sorted().toList();
        }
    }

    private static final class TickingClock extends Clock {
        private Instant now = Instant.parse("2026-12-26T21:29:22Z");

        void advance(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            now = now.plusMillis(1);
            return now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }
    }
}
