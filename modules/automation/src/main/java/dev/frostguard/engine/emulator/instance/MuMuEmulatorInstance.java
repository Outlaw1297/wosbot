package dev.frostguard.engine.emulator.instance;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.frostguard.api.runtime.WorkspacePaths;
import dev.frostguard.engine.emulator.BoundedProcessRunner;
import dev.frostguard.engine.emulator.EmulatorInstance;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Controls MuMu Player emulator instances through the {@code MuMuManager.exe}
 * CLI.  Handles lifecycle operations (boot / shutdown) and ADB serial
 * resolution using MuMu's port-mapping convention.
 */
public class MuMuEmulatorInstance extends EmulatorInstance {

    private static final Logger log = LoggerFactory.getLogger(MuMuEmulatorInstance.class);

    private static final int ADB_BASE_PORT = 16384;
    private static final int ADB_PORT_STRIDE = 32;
    private static final Duration STATE_PROBE_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration ACTION_TIMEOUT = Duration.ofSeconds(45);
    private static final String RUNNING_STATE = "start_finished";
    /** {@code MuMuManager api -v N player_state} ends with {@code check player state: state=<state>}. */
    private static final Pattern PLAYER_STATE = Pattern.compile("state=([A-Za-z_]*)");
    private static final Duration INFO_TIMEOUT = Duration.ofSeconds(10);
    private static final Duration FORCE_EXIT_WAIT = Duration.ofSeconds(10);
    private static final ObjectMapper JSON = new ObjectMapper();
    /**
     * Per-instance processes that a forced close may end. The shared
     * multi-instance window ({@code MuMuNxMain.exe}) is deliberately absent: closing it would
     * stop every instance.
     */
    static final Set<String> INSTANCE_PROCESS_NAMES =
            Set.of("mumunxdevice.exe", "mumuplayer.exe", "mumuvmmheadless.exe");

    /** Serializes the host check with the launch it guards, so no launch starts in between. */
    private static final Object LAUNCH_LOCK = new Object();

    private final ConcurrentHashMap<String, String> reportedStates = new ConcurrentHashMap<>();
    private final MuMuHostWatchdog hostWatchdog;
    private final MuMuInstanceProcesses instanceProcesses;
    private final MuMuRelaunchPause relaunchPause;
    private final MuMuFreezeRecorder freezeRecorder;

    public MuMuEmulatorInstance(String executablePath) {
        this(executablePath, MuMuHostWatchdog.forWindows(), MuMuInstanceProcesses.forWindows(),
                MuMuRelaunchPause.realTime(), freezeRecorder(executablePath));
    }

    MuMuEmulatorInstance(String executablePath, MuMuHostWatchdog hostWatchdog,
            MuMuInstanceProcesses instanceProcesses, MuMuRelaunchPause relaunchPause,
            MuMuFreezeRecorder freezeRecorder) {
        super(executablePath);
        this.hostWatchdog = hostWatchdog;
        this.instanceProcesses = instanceProcesses;
        this.relaunchPause = relaunchPause;
        this.freezeRecorder = freezeRecorder;
    }

    private static MuMuFreezeRecorder freezeRecorder(String executablePath) {
        return new MuMuFreezeRecorder(Paths.get(executablePath).toAbsolutePath().getParent(),
                () -> WorkspacePaths.current().logs().resolve("emulator-freeze"),
                MuMuInstanceProcesses.forWindows(), WindowsThreadDump::write, Clock.systemUTC());
    }

    /**
     * MuMu ADB port formula: {@code 16384 + index × 32}.
     */
    @Override
    protected String getDeviceSerial(String identifier) {
        int idx = Integer.parseInt(identifier);
        return "127.0.0.1:" + (ADB_BASE_PORT + idx * ADB_PORT_STRIDE);
    }

    @Override
    public void launchEmulator(String identifier) {
        if (!relaunchPause.awaitBeforeLaunch(identifier)) {
            return;
        }
        synchronized (LAUNCH_LOCK) {
            hostWatchdog.beforeLaunch(identifier);
            executeManagerAction(identifier, "launch_player");
        }
        freezeRecorder.launched(identifier);
        log.info("Launch requested for MuMu instance {}", identifier);
    }

    @Override
    public void closeEmulator(String identifier) {
        freezeRecorder.awaitRecording();
        executeManagerAction(identifier, "shutdown_player");
        relaunchPause.closed(identifier);
        log.info("Shutdown requested for MuMu instance {}", identifier);
    }

    @Override
    public boolean isRunning(String identifier) {
        try {
            String state = readPlayerState(
                    buildManagerProcess(identifier, "player_state"), STATE_PROBE_TIMEOUT);
            reportedStates.put(identifier, state);
            return RUNNING_STATE.equals(state);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.debug("State probe interrupted for MuMu #{}", identifier);
        } catch (IOException ioe) {
            log.error("Cannot query MuMu state for instance #{}", identifier, ioe);
        }
        reportedStates.remove(identifier);
        return false;
    }

    /** MuMu's state from the last probe, e.g. {@code stopping}; empty when stopped or unknown. */
    @Override
    public String reportedState(String identifier) {
        return reportedStates.getOrDefault(identifier, "");
    }

    /**
     * A hung instance keeps reporting {@code start_finished} after {@code shutdown_player},
     * or stays in {@code stopping} and ignores {@code launch_player} (17-18 Dec 2026).
     * Closes its own processes, found by VM name. The pid {@code MuMuManager info} reports is
     * only a fallback: for a hung instance it can name a process that does not exist.
     */
    @Override
    protected boolean forceStopEmulator(String identifier) {
        freezeRecorder.awaitRecording();
        boolean stopped = closeInstanceProcesses(identifier);
        relaunchPause.closed(identifier);
        return stopped;
    }

    private boolean closeInstanceProcesses(String identifier) {
        Optional<List<Long>> named = instanceProcesses.pidsOf(identifier);
        if (named.isPresent() && !named.get().isEmpty()) {
            boolean allClosed = true;
            for (long pid : named.get()) {
                allClosed &= forceClose(identifier, pid);
            }
            return allClosed;
        }
        OptionalLong reported = reportedPid(identifier);
        boolean reportedAlive = reported.isPresent()
                && ProcessHandle.of(reported.getAsLong()).map(ProcessHandle::isAlive).orElse(false);
        if (reportedAlive) {
            return forceClose(identifier, reported.getAsLong());
        }
        if (named.isEmpty()) {
            log.error("Cannot force-close MuMu instance {}: its processes could not be read and the reported pid ({}) "
                    + "is not running", identifier, reported.isPresent() ? reported.getAsLong() : "none");
            return false;
        }
        log.warn("No running process carries the VM name of MuMu instance {} (reported pid: {}); nothing to force-close",
                identifier, reported.isPresent() ? reported.getAsLong() : "none");
        return true;
    }

    /** The pid MuMu reports for a started instance, or empty when it names none or the query failed. */
    private OptionalLong reportedPid(String identifier) {
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    buildInfoProcess(identifier), INFO_TIMEOUT);
            if (result.timedOut() || result.exitCode() != 0) {
                log.error("MuMu info for instance {} failed (timedOut={}, exit={})",
                        identifier, result.timedOut(), result.exitCode());
                return OptionalLong.empty();
            }
            return instancePid(result.output(), identifier);
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return OptionalLong.empty();
        } catch (IOException ioe) {
            log.error("Cannot query MuMu info for instance {}", identifier, ioe);
            return OptionalLong.empty();
        }
    }

    /** Overridable so tests can record the close instead of ending a process. */
    protected boolean forceClose(String identifier, long pid) {
        ProcessHandle handle = ProcessHandle.of(pid).orElse(null);
        if (handle == null || !handle.isAlive()) {
            log.info("MuMu instance {} process {} has already exited", identifier, pid);
            return true;
        }
        String command = handle.info().command().orElse("");
        if (!isInstanceProcess(command)) {
            log.error("Refusing to force-close pid {} for MuMu instance {}: '{}' is not a MuMu instance process",
                    pid, identifier, command);
            return false;
        }
        log.warn("Force-closing MuMu instance {} process {} ({})", identifier, pid, command);
        if (!handle.destroyForcibly()) {
            log.error("Windows refused to close MuMu instance {} process {}", identifier, pid);
            return false;
        }
        try {
            handle.onExit().get(FORCE_EXIT_WAIT.toSeconds(), TimeUnit.SECONDS);
            return true;
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return false;
        } catch (Exception notYet) {
            return !handle.isAlive();
        }
    }

    /**
     * Reads {@code pid} from {@code MuMuManager info -v <index>} output for a started
     * instance; the index must match so another instance is never closed.
     */
    static OptionalLong instancePid(String infoJson, String identifier) {
        try {
            JsonNode root = JSON.readTree(infoJson == null ? "" : infoJson.substring(Math.max(0, infoJson.indexOf('{'))));
            if (root == null || !identifier.equals(root.path("index").asText())
                    || !root.path("is_process_started").asBoolean(false)) {
                return OptionalLong.empty();
            }
            long pid = root.path("pid").asLong(0);
            return pid > 0 ? OptionalLong.of(pid) : OptionalLong.empty();
        } catch (IOException malformed) {
            return OptionalLong.empty();
        }
    }

    static boolean isInstanceProcess(String command) {
        if (command == null || command.isBlank()) {
            return false;
        }
        int slash = Math.max(command.lastIndexOf('\\'), command.lastIndexOf('/'));
        String name = command.substring(slash + 1).trim().toLowerCase(Locale.ROOT);
        return INSTANCE_PROCESS_NAMES.contains(name);
    }

    @Override
    protected void onScreenCaptureHung(String identifier, String detail) {
        freezeRecorder.record(identifier, detail);
    }

    // ── internal helpers ─────────────────────────────────────────────

    private ProcessBuilder buildInfoProcess(String instanceId) {
        ProcessBuilder pb = new ProcessBuilder(List.of(
                resolveManagerBinary().toString(), "info", "-v", instanceId));
        pb.directory(Paths.get(consolePath).getParent().toFile());
        return pb;
    }

    private Path resolveManagerBinary() {
        return Paths.get(consolePath, "MuMuManager.exe");
    }

    private ProcessBuilder buildManagerProcess(String instanceId, String action) {
        List<String> cmd = List.of(
                resolveManagerBinary().toString(),
                "api", "-v", instanceId, action);
        ProcessBuilder pb = new ProcessBuilder(cmd);
        pb.directory(Paths.get(consolePath).getParent().toFile());
        return pb;
    }

    private void executeManagerAction(String instanceId, String action) {
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(
                    buildManagerProcess(instanceId, action), ACTION_TIMEOUT);
            if (result.timedOut()) {
                log.error("MuMu action '{}' timed out after {} seconds; killed the manager process",
                        action, ACTION_TIMEOUT.toSeconds());
            } else if (result.exitCode() != 0) {
                log.error("MuMu action '{}' exited with code {}", action, result.exitCode());
            }
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            log.debug("MuMu action '{}' interrupted; killed the manager process", action);
        } catch (IOException ioe) {
            log.error("Failed to execute MuMu action '{}'", action, ioe);
        }
    }

    /** The reported player state, or empty when the probe failed, timed out, or named none. */
    static String readPlayerState(ProcessBuilder managerProcess, Duration timeout)
            throws IOException, InterruptedException {
        BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(managerProcess, timeout);
        if (result.timedOut()) {
            log.warn("MuMu state probe timed out after {} seconds; killed the manager process",
                    timeout.toSeconds());
            return "";
        }
        return result.exitCode() == 0 ? playerState(result.output()) : "";
    }

    static String playerState(String output) {
        if (output == null) {
            return "";
        }
        Matcher matcher = PLAYER_STATE.matcher(output);
        String state = "";
        while (matcher.find()) {
            state = matcher.group(1);
        }
        return state;
    }
}
