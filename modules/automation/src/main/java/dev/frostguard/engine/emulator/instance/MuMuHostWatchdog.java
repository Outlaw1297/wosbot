package dev.frostguard.engine.emulator.instance;

import dev.frostguard.engine.emulator.BoundedProcessRunner;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.function.LongSupplier;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Restarts MuMu's shared {@code MuMuNxMain.exe} before a launch once it has leaked too many
 * threads.
 *
 * <p>Every {@code MuMuManager api player_state} call leaves about 1.3 threads behind in
 * MuMuNxMain, and nothing frees them while it runs. On 20 Dec 2026 it held 121,808 threads,
 * 367,148 handles and 12.3 GB of private memory after two days, which slowed the whole PC
 * ({@code tasklist} took 24 seconds instead of 0.2). Killing it with no instance running
 * freed all of that. A leftover MuMuNxMain can also swallow a {@code launch_player}, and
 * killing it before the launch is the reported workaround (AzurLaneAutoScript issue 5994).
 *
 * <p>The check runs at most every {@link #RECHECK_INTERVAL}, right before a launch, and kills
 * MuMuNxMain only when no MuMu instance process is running anywhere on the PC, including one
 * the operator started: MuMuNxMain owns the multi-instance window, and closing it under a
 * running instance could break that instance.
 */
final class MuMuHostWatchdog {

    private static final Logger log = LoggerFactory.getLogger(MuMuHostWatchdog.class);

    /** Uncached status checks leaked about 3,900 threads an hour (3,018 player_state calls). */
    static final int THREAD_LIMIT = 20_000;
    static final Duration RECHECK_INTERVAL = Duration.ofMinutes(10);

    static final String MAIN_PROCESS = "mumunxmain.exe";

    enum Outcome { NOT_DUE, PROBE_FAILED, NOT_RUNNING, HEALTHY, INSTANCE_RUNNING, RESTARTED, KILL_FAILED }

    record HostProcess(String name, long pid, int threads, int handles) {
        boolean is(String processName) {
            return name.toLowerCase(Locale.ROOT).equals(processName);
        }

        boolean isInstance() {
            return MuMuEmulatorInstance.INSTANCE_PROCESS_NAMES.contains(name.toLowerCase(Locale.ROOT));
        }
    }

    interface Host {
        /** One snapshot of MuMuNxMain and the instance processes; empty when the probe failed. */
        Optional<List<HostProcess>> snapshot();

        /** Closes MuMuNxMain {@code pid}; true when it is gone. */
        boolean killMain(long pid);
    }

    private final Host host;
    private final LongSupplier nowMs;
    private long nextCheckAtMs = Long.MIN_VALUE;

    MuMuHostWatchdog(Host host, LongSupplier nowMs) {
        this.host = host;
        this.nowMs = nowMs;
    }

    static MuMuHostWatchdog forWindows() {
        return new MuMuHostWatchdog(new WindowsHost(),
                () -> TimeUnit.NANOSECONDS.toMillis(System.nanoTime()));
    }

    synchronized Outcome beforeLaunch(String instanceId) {
        long now = nowMs.getAsLong();
        if (now < nextCheckAtMs) {
            return Outcome.NOT_DUE;
        }
        nextCheckAtMs = now + RECHECK_INTERVAL.toMillis();

        Optional<List<HostProcess>> snapshot = host.snapshot();
        if (snapshot.isEmpty()) {
            log.warn("Could not read MuMuNxMain thread counts before launching MuMu instance {}; "
                    + "checking again in {} minutes", instanceId, RECHECK_INTERVAL.toMinutes());
            return Outcome.PROBE_FAILED;
        }
        List<HostProcess> mains = snapshot.get().stream().filter(p -> p.is(MAIN_PROCESS)).toList();
        if (mains.isEmpty()) {
            log.info("MuMuNxMain is not running before launching MuMu instance {}", instanceId);
            return Outcome.NOT_RUNNING;
        }
        List<HostProcess> bloated = mains.stream().filter(p -> p.threads() >= THREAD_LIMIT).toList();
        if (bloated.isEmpty()) {
            mains.forEach(p -> log.info("MuMuNxMain pid {} holds {} threads and {} handles (restart at {} threads)",
                    p.pid(), p.threads(), p.handles(), THREAD_LIMIT));
            return Outcome.HEALTHY;
        }
        List<HostProcess> instances = snapshot.get().stream().filter(HostProcess::isInstance).toList();
        if (!instances.isEmpty()) {
            bloated.forEach(p -> log.warn("MuMuNxMain pid {} holds {} threads and {} handles, but MuMu instance "
                            + "processes are running ({}); not restarting it before launching instance {}",
                    p.pid(), p.threads(), p.handles(), describe(instances), instanceId));
            return Outcome.INSTANCE_RUNNING;
        }
        boolean allClosed = true;
        for (HostProcess main : bloated) {
            if (host.killMain(main.pid())) {
                log.warn("Restarted MuMu's host before launching instance {}: closed MuMuNxMain pid {} "
                                + "({} threads, {} handles, limit {}); no MuMu instance was running",
                        instanceId, main.pid(), main.threads(), main.handles(), THREAD_LIMIT);
            } else {
                allClosed = false;
                log.error("Could not close MuMuNxMain pid {} ({} threads, {} handles) before launching instance {}",
                        main.pid(), main.threads(), main.handles(), instanceId);
            }
        }
        return allClosed ? Outcome.RESTARTED : Outcome.KILL_FAILED;
    }

    private static String describe(List<HostProcess> processes) {
        return String.join(", ", processes.stream().map(p -> p.name() + " pid " + p.pid()).toList());
    }

    private static final Pattern SNAPSHOT_LINE = Pattern.compile("^(\\S+) (\\d+) (\\d+) (\\d+)$");

    /** Parses {@code <name> <pid> <threads> <handles>} lines; PowerShell progress noise is ignored. */
    static List<HostProcess> parseSnapshot(String output) {
        List<HostProcess> processes = new ArrayList<>();
        if (output == null) {
            return processes;
        }
        for (String line : output.split("\\R")) {
            Matcher m = SNAPSHOT_LINE.matcher(line.trim());
            if (m.matches()) {
                try {
                    processes.add(new HostProcess(m.group(1), Long.parseLong(m.group(2)),
                            Integer.parseInt(m.group(3)), Integer.parseInt(m.group(4))));
                } catch (NumberFormatException ignored) {
                    // A count that does not fit is not a line this probe wrote.
                }
            }
        }
        return processes;
    }

    /**
     * Reads thread and handle counts from WMI, which reports them without enumerating the
     * threads and sees process names even for elevated processes.
     */
    static final class WindowsHost implements Host {
        private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(20);
        private static final Duration EXIT_WAIT = Duration.ofSeconds(10);
        private static final String SCRIPT = "$ProgressPreference='SilentlyContinue'; "
                + "Get-CimInstance -ClassName Win32_Process -Filter \"Name='MuMuNxMain.exe' OR "
                + "Name='MuMuNxDevice.exe' OR Name='MuMuPlayer.exe' OR Name='MuMuVMMHeadless.exe'\" | "
                + "ForEach-Object { '{0} {1} {2} {3}' -f $_.Name, $_.ProcessId, $_.ThreadCount, $_.HandleCount }";

        @Override
        public Optional<List<HostProcess>> snapshot() {
            String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
            ProcessBuilder pb = new ProcessBuilder(List.of(
                    "powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded));
            try {
                BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(pb, PROBE_TIMEOUT);
                if (result.timedOut() || result.exitCode() != 0) {
                    log.warn("MuMu host probe failed (timedOut={}, exit={})", result.timedOut(), result.exitCode());
                    return Optional.empty();
                }
                return Optional.of(parseSnapshot(result.output()));
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return Optional.empty();
            } catch (IOException ioe) {
                log.warn("Cannot run the MuMu host probe", ioe);
                return Optional.empty();
            }
        }

        @Override
        public boolean killMain(long pid) {
            ProcessHandle handle = ProcessHandle.of(pid).orElse(null);
            if (handle == null || !handle.isAlive()) {
                return true;
            }
            String command = handle.info().command().orElse("");
            int slash = Math.max(command.lastIndexOf('\\'), command.lastIndexOf('/'));
            String name = command.substring(slash + 1).trim().toLowerCase(Locale.ROOT);
            if (!command.isBlank() && !MAIN_PROCESS.equals(name)) {
                log.error("Refusing to close pid {}: '{}' is not MuMuNxMain", pid, command);
                return false;
            }
            if (!handle.destroyForcibly()) {
                return false;
            }
            try {
                handle.onExit().get(EXIT_WAIT.toSeconds(), TimeUnit.SECONDS);
                return true;
            } catch (InterruptedException ie) {
                Thread.currentThread().interrupt();
                return false;
            } catch (Exception notYet) {
                return !handle.isAlive();
            }
        }
    }
}
