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
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Finds the processes of one MuMu instance by the VM name on their command line.
 *
 * <p>{@code MuMuManager info} can name a process that does not exist while the real one hangs.
 * On 22 Dec 2026 it reported pid 165 for instance 0, whose frozen window was pid 367400, so
 * every forced close concluded the instance had already exited and it stayed frozen until the
 * operator closed it. The command line, {@code MuMuNxDevice.exe [-v 1] --vm
 * MuMuPlayerGlobal-15.0-1}, always carries the instance index as the VM name's last part.
 */
final class MuMuInstanceProcesses {

    private static final Logger log = LoggerFactory.getLogger(MuMuInstanceProcesses.class);

    private static final Duration PROBE_TIMEOUT = Duration.ofSeconds(20);
    /** Java reports no command line for other processes on Windows, so WMI supplies it. */
    private static final String SCRIPT = "$ProgressPreference='SilentlyContinue'; "
            + "Get-CimInstance -ClassName Win32_Process -ErrorAction Stop -Filter \"Name='MuMuNxDevice.exe' OR "
            + "Name='MuMuPlayer.exe' OR Name='MuMuVMMHeadless.exe'\" | "
            + "ForEach-Object { '{0} {1} {2}' -f $_.Name, $_.ProcessId, $_.CommandLine }";
    private static final Pattern PROCESS_LINE = Pattern.compile("^(\\S+\\.exe) (\\d+) (.*)$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern VM_NAME = Pattern.compile("--vm\\s+\"?[^\\s\"]*-(\\d+)\"?(?=\\s|$)");

    interface Source {
        /** One line per MuMu instance process; empty when the query failed. */
        Optional<String> read();
    }

    private final Source source;

    MuMuInstanceProcesses(Source source) {
        this.source = source;
    }

    static MuMuInstanceProcesses forWindows() {
        return new MuMuInstanceProcesses(MuMuInstanceProcesses::queryWindows);
    }

    /** The pids that belong to {@code identifier}; empty optional when they could not be read. */
    Optional<List<Long>> pidsOf(String identifier) {
        return source.read().map(output -> parse(output, identifier));
    }

    static List<Long> parse(String output, String identifier) {
        List<Long> pids = new ArrayList<>();
        for (String line : output.split("\\R")) {
            Matcher process = PROCESS_LINE.matcher(line.trim());
            if (!process.matches() || !MuMuEmulatorInstance.isInstanceProcess(process.group(1))) {
                continue;
            }
            Matcher vm = VM_NAME.matcher(process.group(3));
            if (vm.find() && vm.group(1).equals(identifier)) {
                pids.add(Long.parseLong(process.group(2)));
            }
        }
        return pids;
    }

    private static Optional<String> queryWindows() {
        String encoded = Base64.getEncoder().encodeToString(SCRIPT.getBytes(StandardCharsets.UTF_16LE));
        ProcessBuilder pb = new ProcessBuilder(List.of(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded));
        try {
            BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(pb, PROBE_TIMEOUT);
            if (result.timedOut() || result.exitCode() != 0) {
                log.warn("MuMu process query failed (timedOut={}, exit={})", result.timedOut(), result.exitCode());
                return Optional.empty();
            }
            return Optional.of(result.output());
        } catch (InterruptedException ie) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (IOException ioe) {
            log.warn("Cannot run the MuMu process query", ioe);
            return Optional.empty();
        }
    }
}
