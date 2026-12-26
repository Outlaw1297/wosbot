package dev.frostguard.engine.emulator.instance;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Supplier;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Keeps the evidence of a frozen MuMu instance before the recovery closes it.
 *
 * <p>About one start in six froze from 22 to 26 Dec 2026: the renderer stops, screencap
 * returns nothing, and the instance still reports running. MuMu keeps only about six logs per
 * instance, and the thread stacks that could name the cause are gone once it is closed.
 *
 * <p>One recording is made per launch. Every method is synchronized, so
 * {@link #awaitRecording()} lets a close on another thread wait for a recording to finish.
 */
final class MuMuFreezeRecorder {

    private static final Logger log = LoggerFactory.getLogger(MuMuFreezeRecorder.class);

    static final int RECORDINGS_KEPT = 10;
    private static final int LOGS_PER_KIND = 2;
    private static final DateTimeFormatter FOLDER_TIME =
            DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss.SSS'Z'").withZone(ZoneOffset.UTC);
    private static final Pattern RECORDING_NAME = Pattern.compile("\\d{8}T\\d{6}\\.\\d{3}Z-emulator-\\d+");
    private static final Pattern VM_LOG = Pattern.compile("(shell|VBox|api|vboxmanager)\\.log(\\.\\d+)?");

    interface Dumper {
        void dump(long pid, Path target) throws IOException, InterruptedException;
    }

    private final Path muMuRoot;
    private final Supplier<Path> recordings;
    private final MuMuInstanceProcesses processes;
    private final Dumper dumper;
    private final Clock clock;
    private final Map<String, Instant> launchedAt = new HashMap<>();
    private final Set<String> recorded = new HashSet<>();

    /** @param muMuRoot MuMu's installation folder, which holds {@code vms} and {@code nx_device} */
    MuMuFreezeRecorder(Path muMuRoot, Supplier<Path> recordings, MuMuInstanceProcesses processes, Dumper dumper,
            Clock clock) {
        this.muMuRoot = muMuRoot;
        this.recordings = recordings;
        this.processes = processes;
        this.dumper = dumper;
        this.clock = clock;
    }

    synchronized void launched(String identifier) {
        launchedAt.put(identifier, clock.instant());
        recorded.remove(identifier);
    }

    /** Returns once no recording is running. */
    synchronized void awaitRecording() {
        // Entering the monitor is the wait.
    }

    /** Never throws: missing evidence must not stop the recovery. */
    synchronized Optional<Path> record(String identifier, String reason) {
        if (!recorded.add(identifier)) {
            return Optional.empty();
        }
        Instant now = clock.instant();
        Path folder = recordings.get().resolve(FOLDER_TIME.format(now) + "-emulator-" + identifier);
        List<String> summary = new ArrayList<>();
        summary.add("emulator: " + identifier);
        summary.add("recorded at: " + now);
        Instant launch = launchedAt.get(identifier);
        summary.add("launched at: " + (launch == null ? "before this Frostguard session"
                : launch + " (" + Duration.between(launch, now).toSeconds() + " seconds earlier)"));
        summary.add("reason: " + reason);
        try {
            Files.createDirectories(folder);
            dumpProcesses(identifier, folder, summary);
            if (!Thread.currentThread().isInterrupted()) {
                copyLogs(identifier, folder, summary);
            }
            Files.write(folder.resolve("summary.txt"), summary);
            log.warn("MuMu instance {} looks frozen ({}); saved its thread stacks and logs in logs/{}/{}",
                    identifier, reason, folder.getParent().getFileName(), folder.getFileName());
            deleteOldRecordings(folder.getParent());
            return Optional.of(folder);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not record the frozen MuMu instance {}: {}", identifier, e.toString());
            return Optional.empty();
        }
    }

    private void dumpProcesses(String identifier, Path folder, List<String> summary) {
        List<Long> pids = processes.pidsOf(identifier).orElse(List.of());
        if (pids.isEmpty()) {
            summary.add("thread stacks: no process of this instance was found");
        }
        for (long pid : pids) {
            String name = "process-" + pid + ".dmp";
            try {
                dumper.dump(pid, folder.resolve(name));
                summary.add("thread stacks: " + name);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                summary.add("thread stacks of " + pid + ": interrupted");
                return;
            } catch (IOException e) {
                summary.add("thread stacks of " + pid + ": " + e.getMessage());
                log.warn("Could not save the thread stacks of MuMu instance {}: {}", identifier, e.getMessage());
            }
        }
    }

    private void copyLogs(String identifier, Path folder, List<String> summary) {
        String index = Pattern.quote(identifier);
        List<Path> logs = new ArrayList<>();
        for (Path vm : list(muMuRoot.resolve("vms"), ".*-" + index)) {
            for (String kind : List.of("shell", "VBox", "api", "vboxmanager")) {
                logs.addAll(newest(list(vm.resolve("logs"), Pattern.quote(kind) + "\\.log(\\.\\d+)?")));
            }
        }
        for (Path device : list(muMuRoot.resolve("nx_device"), ".*")) {
            logs.addAll(newest(list(device.resolve("device").resolve("graphics_log"),
                    "log\\..*-" + index + "(\\.\\d+)?\\.txt")));
        }
        int copied = 0;
        for (Path source : logs) {
            String name = VM_LOG.matcher(source.getFileName().toString()).matches()
                    ? source.getFileName().toString() : "graphics-" + source.getFileName();
            try {
                Files.copy(source, folder.resolve(name));
                copied++;
            } catch (IOException e) {
                summary.add("log " + name + ": " + e);
            }
        }
        summary.add("MuMu logs copied: " + copied);
    }

    private static List<Path> newest(List<Path> files) {
        return files.stream()
                .sorted(Comparator.comparing(MuMuFreezeRecorder::modified).reversed())
                .limit(LOGS_PER_KIND)
                .toList();
    }

    private static FileTime modified(Path file) {
        try {
            return Files.getLastModifiedTime(file);
        } catch (IOException e) {
            return FileTime.fromMillis(0);
        }
    }

    private static List<Path> list(Path folder, String name) {
        Pattern pattern = Pattern.compile(name);
        try (Stream<Path> entries = Files.list(folder)) {
            return entries.filter(entry -> pattern.matcher(entry.getFileName().toString()).matches())
                    .sorted().toList();
        } catch (IOException missing) {
            return List.of();
        }
    }

    /** Only folders this class named are removed. */
    private static void deleteOldRecordings(Path parent) {
        List<Path> folders = list(parent, RECORDING_NAME.pattern());
        for (Path old : folders.subList(0, Math.max(0, folders.size() - RECORDINGS_KEPT))) {
            try (Stream<Path> files = Files.list(old)) {
                for (Path file : files.toList()) {
                    Files.delete(file);
                }
                Files.delete(old);
            } catch (IOException e) {
                log.warn("Could not remove the old freeze recording {}: {}", old.getFileName(), e.toString());
            }
        }
    }
}
