package dev.frostguard.engine.emulator.instance;

import dev.frostguard.engine.emulator.BoundedProcessRunner;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Base64;
import java.util.List;

/**
 * Writes a Windows minidump with the thread stacks, thread times and handles of one process.
 *
 * <p>It leaves out the full memory: MuMuNxDevice holds the whole Android guest, and the stacks
 * are what show where a hung renderer waits. The process is only read and keeps running.
 */
final class WindowsThreadDump {

    private static final Duration TIMEOUT = Duration.ofSeconds(30);

    /**
     * 0x0450 is PROCESS_VM_READ, PROCESS_DUP_HANDLE and PROCESS_QUERY_INFORMATION. 0x1124 is
     * MiniDumpWithHandleData, WithUnloadedModules, WithProcessThreadData and WithThreadInfo.
     */
    private static final String SCRIPT = """
            $ProgressPreference='SilentlyContinue'; $ErrorActionPreference='Stop'
            Add-Type -TypeDefinition @'
            using System; using System.ComponentModel; using System.IO; using System.Runtime.InteropServices;
            using Microsoft.Win32.SafeHandles;
            public static class FrostguardDump {
              [DllImport("kernel32.dll", SetLastError=true)]
              static extern IntPtr OpenProcess(uint access, bool inherit, int pid);
              [DllImport("kernel32.dll")] static extern bool CloseHandle(IntPtr handle);
              [DllImport("dbghelp.dll", SetLastError=true)]
              static extern bool MiniDumpWriteDump(IntPtr process, int pid, SafeFileHandle file, uint type,
                  IntPtr exception, IntPtr stream, IntPtr callback);
              public static void Write(int pid, string path) {
                IntPtr process = OpenProcess(0x0450, false, pid);
                if (process == IntPtr.Zero) throw new Win32Exception(Marshal.GetLastWin32Error());
                try {
                  using (var file = new FileStream(path, FileMode.CreateNew)) {
                    if (!MiniDumpWriteDump(process, pid, file.SafeFileHandle, 0x1124,
                        IntPtr.Zero, IntPtr.Zero, IntPtr.Zero)) {
                      throw new Win32Exception(Marshal.GetLastWin32Error());
                    }
                  }
                } finally { CloseHandle(process); }
              }
            }
            '@
            [FrostguardDump]::Write(%d, '%s')
            """;

    private WindowsThreadDump() {
    }

    static void write(long pid, Path target) throws IOException, InterruptedException {
        String script = SCRIPT.formatted(pid, target.toAbsolutePath().toString().replace("'", "''"));
        String encoded = Base64.getEncoder().encodeToString(script.getBytes(StandardCharsets.UTF_16LE));
        BoundedProcessRunner.ProcessResult result = BoundedProcessRunner.run(new ProcessBuilder(List.of(
                "powershell.exe", "-NoProfile", "-NonInteractive", "-EncodedCommand", encoded)), TIMEOUT);
        if (result.timedOut() || result.exitCode() != 0) {
            Files.deleteIfExists(target);
            throw new IOException("dump of pid " + pid + " failed (timedOut=" + result.timedOut()
                    + ", exit=" + result.exitCode() + "): " + result.output().strip());
        }
    }
}
