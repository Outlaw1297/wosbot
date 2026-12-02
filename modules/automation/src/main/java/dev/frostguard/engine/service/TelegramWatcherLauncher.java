package dev.frostguard.engine.service;

import dev.frostguard.api.runtime.RuntimeChannel;
import dev.frostguard.api.runtime.WorkspacePaths;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.channels.OverlappingFileLockException;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TelegramWatcherLauncher {

    private static final Logger logger = LoggerFactory.getLogger(TelegramWatcherLauncher.class);
    private static final String WATCHER_LAUNCHER_PROPERTY = "frostguard.watcher.launcher";

    public static void startWatcherIfNotRunning() {
        closeOtherChannelWatchers();
        if (isWatcherRunning()) {
            logger.info("Telegram Watcher is already running.");
            return;
        }

        repairBotJarPath();
        logger.info("Telegram Watcher is not running. Attempting to start it...");
        File launcher = resolveLauncher();

        if (launcher != null && launcher.exists()) {
            try {
                ProcessBuilder pb = isNativeLauncher(launcher)
                        ? new ProcessBuilder(launcher.getAbsolutePath())
                        : new ProcessBuilder("cmd", "/c", "start", "\"FG-TG-Watcher\"", "/b", launcher.getName());
                pb.directory(launcher.getParentFile());
                pb.environment().put("FROSTGUARD_WORKSPACE", WorkspacePaths.current().root().toString());
                pb.environment().put("FROSTGUARD_CHANNEL",
                        WorkspacePaths.current().channel().directoryName());
                pb.start();
                logger.info("Executed {}", launcher.getAbsolutePath());
            } catch (IOException e) {
                logger.error("Failed to start Telegram Watcher launcher", e);
            }
        } else {
            logger.warn("Could not locate the Telegram Watcher launcher.");
        }
    }

    /**
     * After startup, wait until this workspace's watcher holds its lock and the
     * local command server answers. Starts the watcher once if it is still down.
     */
    public static TelegramStartupCheck confirmAtStartup() {
        boolean watcherRunning = awaitRunning(Duration.ofSeconds(5));
        if (!watcherRunning) {
            startWatcherIfNotRunning();
            watcherRunning = awaitRunning(Duration.ofSeconds(5));
        }
        boolean commandsReady = TelegramBotService.getInstance().localCommandsAnswer();
        logger.info("Telegram startup check: app commands {}, watcher {}",
                commandsReady ? "ready" : "not answering",
                watcherRunning ? "running" : "not running");
        return new TelegramStartupCheck(commandsReady, watcherRunning);
    }

    public record TelegramStartupCheck(boolean commandsReady, boolean watcherRunning) {
    }

    static boolean awaitRunning(Duration timeout) {
        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            if (isWatcherRunning()) {
                return true;
            }
            if (System.nanoTime() >= deadline) {
                return false;
            }
            try {
                Thread.sleep(200);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                return isWatcherRunning();
            }
        }
    }

    private static void repairBotJarPath() {
        Path config = WorkspacePaths.current().watcherConfig();
        repairBotJarPath(config, DesktopJarLocator.detect());
    }

    static void repairBotJarPath(Path config, java.util.Optional<Path> detectedPath) {
        if (!Files.isRegularFile(config)) return;

        Properties properties = new Properties();
        try (java.io.FileInputStream input = new java.io.FileInputStream(config.toFile())) {
            properties.load(input);
        } catch (IOException e) {
            logger.warn("Could not read Telegram Watcher configuration {}: {}", config, e.getMessage());
            return;
        }

        String configuredPath = properties.getProperty("botJarPath", "").trim();
        try {
            if (!configuredPath.isBlank() && Files.isRegularFile(Path.of(configuredPath))) return;
        } catch (java.nio.file.InvalidPathException ignored) {
            // Replace malformed persisted paths when a source artifact can be detected.
        }

        detectedPath.filter(Files::isRegularFile).ifPresent(path -> {
            properties.setProperty("botJarPath", path.toString());
            try (FileOutputStream output = new FileOutputStream(config.toFile())) {
                properties.store(output,
                        "Frostguard Telegram Watcher configuration (auto-generated by bot UI)");
                logger.info("Auto-detected Telegram bot JAR at {}", path);
            } catch (IOException e) {
                logger.warn("Could not persist auto-detected Telegram bot JAR {}: {}",
                        path, e.getMessage());
            }
        });
    }

    /**
     * Nightly Dev takes the Telegram bot when it opens. Stable and Nightly watcher
     * processes are closed so only this channel's watcher remains.
     */
    public static void closeOtherChannelWatchers() {
        if (WorkspacePaths.current().channel() != RuntimeChannel.NIGHTLY_DEV) {
            return;
        }
        File ownLauncher = resolveLauncher();
        Path ownPath = ownLauncher == null ? null : ownLauncher.toPath();
        String ownWorkspace = WorkspacePaths.current().root().toString();
        int closed = 0;
        for (ProcessHandle handle : ProcessHandle.allProcesses().toList()) {
            if (handle.pid() == ProcessHandle.current().pid()) {
                continue;
            }
            String commandLine = handle.info().commandLine().orElse("");
            String command = handle.info().command().orElse("");
            if (command.isBlank()) {
                command = commandFromLine(commandLine);
            }
            if (!isOtherChannelWatcher(command, commandLine, ownPath, ownWorkspace)) {
                continue;
            }
            logger.info("Closing other Telegram watcher PID {} so Nightly Dev is the only watcher.",
                    handle.pid());
            handle.destroyForcibly();
            closed++;
        }
        if (closed > 0) {
            logger.info("Closed {} other Telegram watcher process(es).", closed);
        }
    }

    static boolean isOtherChannelWatcher(String command, String commandLine, Path ownLauncher,
            String ownWorkspace) {
        if (ownLauncher != null && sameExecutable(ownLauncher.toString(), command)) {
            return false;
        }
        String name = executableName(command);
        if (name.equals("frostguardnightlydevwatcher.exe")) {
            return false;
        }
        if (name.equals("frostguardnightlywatcher.exe") || name.equals("frostguardwatcher.exe")) {
            return true;
        }
        String line = commandLine == null ? "" : commandLine.toLowerCase(Locale.ROOT);
        if (!line.contains("dev.frostguard.watcher.telegramwatcher")) {
            return false;
        }
        return ownWorkspace == null || ownWorkspace.isBlank()
                || commandLine == null || !commandLine.contains(ownWorkspace);
    }

    static String commandFromLine(String commandLine) {
        if (commandLine == null) {
            return "";
        }
        String trimmed = commandLine.trim();
        if (trimmed.startsWith("\"")) {
            int end = trimmed.indexOf('"', 1);
            return end > 1 ? trimmed.substring(1, end) : "";
        }
        int space = trimmed.indexOf(' ');
        return space < 0 ? trimmed : trimmed.substring(0, space);
    }

    private static String executableName(String command) {
        if (command == null || command.isBlank()) {
            return "";
        }
        try {
            Path file = Path.of(command.trim()).getFileName();
            return file == null ? "" : file.toString().toLowerCase(Locale.ROOT);
        } catch (RuntimeException invalidPath) {
            return "";
        }
    }

    /**
     * Stops this workspace's watcher when its configuration asks Frostguard to
     * close the watcher with the desktop. Another channel's watcher is left running.
     */
    public static void stopWatcherOnShutdown() {
        try {
            if (!stopOnExitEnabled(WorkspacePaths.current().watcherConfig())) {
                return;
            }
            logger.info("Stopping the Telegram watcher because Frostguard is closing.");
            stopWatcher();
        } catch (Exception e) {
            logger.warn("Could not stop the Telegram watcher: {}", e.getMessage());
        }
    }

    /** Stops the watcher recorded for the current workspace. */
    public static void stopWatcher() {
        WorkspacePaths workspace = WorkspacePaths.current();
        boolean stopped = stopRecordedWatcher(workspace.watcherPid());
        if (!stopped) {
            stopped = stopMatchingLauncher(resolveLauncher());
        }
        if (stopped) {
            logger.info("Telegram watcher for {} stopped.", workspace.channel().directoryName());
        }
    }

    public static boolean stopOnExitEnabled(Path config) {
        if (config == null || !Files.isRegularFile(config)) {
            return false;
        }
        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(config)) {
            properties.load(input);
        } catch (IOException e) {
            logger.warn("Could not read Telegram watcher stop setting {}: {}", config, e.getMessage());
            return false;
        }
        return Boolean.parseBoolean(properties.getProperty("stopOnExit", "false"));
    }

    static boolean stopRecordedWatcher(Path pidFile) {
        if (pidFile == null || !Files.isRegularFile(pidFile)) {
            return false;
        }
        List<String> lines;
        try {
            lines = Files.readAllLines(pidFile);
        } catch (IOException e) {
            logger.warn("Could not read watcher pid {}: {}", pidFile, e.getMessage());
            return false;
        }
        if (lines.isEmpty() || lines.get(0).isBlank()) {
            return false;
        }
        long pid;
        try {
            pid = Long.parseLong(lines.get(0).trim());
        } catch (NumberFormatException e) {
            return false;
        }
        String recordedCommand = lines.size() > 1 ? lines.get(1).trim() : "";
        ProcessHandle handle = ProcessHandle.of(pid).orElse(null);
        if (handle == null || !handle.isAlive()) {
            deletePidFile(pidFile);
            return false;
        }
        String liveCommand = handle.info().command().orElse("");
        if (!sameExecutable(recordedCommand, liveCommand)) {
            logger.warn("Refusing to stop PID {} because it is not the recorded Telegram watcher.", pid);
            return false;
        }
        endProcess(handle);
        deletePidFile(pidFile);
        return true;
    }

    static boolean stopMatchingLauncher(File launcher) {
        if (launcher == null || !launcher.isFile() || !isNativeLauncher(launcher)) {
            return false;
        }
        Path expected = launcher.toPath().toAbsolutePath().normalize();
        boolean stopped = false;
        for (ProcessHandle handle : ProcessHandle.allProcesses().toList()) {
            if (handle.pid() == ProcessHandle.current().pid()) {
                continue;
            }
            if (!sameExecutable(expected.toString(), handle.info().command().orElse(""))) {
                continue;
            }
            endProcess(handle);
            stopped = true;
        }
        return stopped;
    }

    static boolean sameExecutable(String recorded, String live) {
        if (recorded == null || recorded.isBlank() || live == null || live.isBlank()) {
            return false;
        }
        try {
            return Path.of(recorded).toAbsolutePath().normalize()
                    .equals(Path.of(live).toAbsolutePath().normalize());
        } catch (RuntimeException invalidPath) {
            return false;
        }
    }

    private static void endProcess(ProcessHandle handle) {
        handle.destroy();
        try {
            handle.onExit().get(3, TimeUnit.SECONDS);
        } catch (Exception stillRunning) {
            handle.destroyForcibly();
        }
    }

    private static void deletePidFile(Path pidFile) {
        try {
            Files.deleteIfExists(pidFile);
        } catch (IOException ignored) {
            // The watcher shutdown hook removes the file when the process exits cleanly.
        }
    }

    public static boolean isWatcherRunning() {
        return isWatcherRunning(WorkspacePaths.current().watcherLock());
    }

    static boolean isWatcherRunning(Path lockPath) {
        try {
            Files.createDirectories(lockPath.getParent());
            try (FileChannel channel = FileChannel.open(lockPath,
                    StandardOpenOption.CREATE, StandardOpenOption.WRITE)) {
                try (FileLock lock = channel.tryLock()) {
                    return lock == null;
                } catch (OverlappingFileLockException lockedInThisProcess) {
                    return true;
                }
            }
        } catch (Exception e) {
            logger.warn("Could not inspect watcher lock {}: {}", lockPath, e.getMessage());
            return false;
        }
    }

    private static File resolveLauncher() {
        String packagedLauncher = System.getProperty(WATCHER_LAUNCHER_PROPERTY, "").trim();
        if (!packagedLauncher.isBlank()) {
            File launcher = new File(packagedLauncher);
            if (launcher.isFile()) {
                return launcher;
            }
        }
        // Try to load the jar path from the active workspace.
        try {
            Path cfg = WorkspacePaths.current().watcherConfig();
            if (Files.exists(cfg)) {
                Properties props = new Properties();
                try (java.io.FileInputStream fis = new java.io.FileInputStream(cfg.toFile())) {
                    props.load(fis);
                }
                String jarPath = props.getProperty("botJarPath", "");
                if (!jarPath.isBlank()) {
                    File dir = new File(jarPath).getParentFile();
                    for (int i = 0; i < 5 && dir != null; i++) {
                        File bat = new File(dir, "fg-watcher.bat");
                        if (bat.exists()) return bat;
                        File sourceLauncher = new File(dir,
                                "packaging/desktop/src/main/windows/Start-Frostguard-Watcher.bat");
                        if (sourceLauncher.exists()) return sourceLauncher;
                        dir = dir.getParentFile();
                    }
                }
            }
        } catch (Exception ignored) {}

        // Fallback: walk up from current working dir
        File dir = new File(System.getProperty("user.dir"));
        for (int i = 0; i < 5 && dir != null; i++) {
            File bat = new File(dir, "fg-watcher.bat");
            if (bat.exists()) return bat;
            File sourceLauncher = new File(dir,
                    "packaging/desktop/src/main/windows/Start-Frostguard-Watcher.bat");
            if (sourceLauncher.exists()) return sourceLauncher;
            dir = dir.getParentFile();
        }

        return null;
    }

    private static boolean isNativeLauncher(File launcher) {
        return launcher.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".exe");
    }
}
