package dev.frostguard.engine.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.InputStream;
import java.io.OutputStream;
import java.nio.channels.FileChannel;
import java.nio.channels.FileLock;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.Optional;
import java.util.Properties;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class TelegramWatcherLauncherTest {

    @TempDir
    Path tempDir;

    @Test
    void persistsDetectedDesktopJarWhenConfiguredPathIsBlank() throws Exception {
        Path config = tempDir.resolve("watcher/telegram-watcher.properties");
        Files.createDirectories(config.getParent());
        Files.writeString(config, "token=secret\nchatId=123\nbotJarPath=\nlocalPort=8765\n");
        Path desktopJar = Files.createFile(tempDir.resolve("frostguard-desktop-3.0.2.jar"));

        TelegramWatcherLauncher.repairBotJarPath(config, Optional.of(desktopJar));

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(config)) {
            properties.load(input);
        }
        assertEquals(desktopJar.toString(), properties.getProperty("botJarPath"));
        assertEquals("secret", properties.getProperty("token"));
        assertEquals("123", properties.getProperty("chatId"));
        assertEquals("8765", properties.getProperty("localPort"));
    }

    @Test
    void preservesExistingValidDesktopJar() throws Exception {
        Path configuredJar = Files.createFile(tempDir.resolve("configured.jar"));
        Path detectedJar = Files.createFile(tempDir.resolve("detected.jar"));
        Path config = tempDir.resolve("telegram-watcher.properties");
        Properties configuredProperties = new Properties();
        configuredProperties.setProperty("botJarPath", configuredJar.toString());
        try (OutputStream output = Files.newOutputStream(config)) {
            configuredProperties.store(output, "test");
        }

        TelegramWatcherLauncher.repairBotJarPath(config, Optional.of(detectedJar));

        Properties properties = new Properties();
        try (InputStream input = Files.newInputStream(config)) {
            properties.load(input);
        }
        assertEquals(configuredJar.toString(), properties.getProperty("botJarPath"));
    }

    @Test
    void reportsWatcherRunningOnlyWhileWorkspaceLockIsHeld() throws Exception {
        Path lockPath = tempDir.resolve("watcher/watcher.lock");
        assertFalse(TelegramWatcherLauncher.isWatcherRunning(lockPath));

        try (FileChannel channel = FileChannel.open(lockPath,
                StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                FileLock lock = channel.lock()) {
            assertTrue(TelegramWatcherLauncher.isWatcherRunning(lockPath));
        }

        assertFalse(TelegramWatcherLauncher.isWatcherRunning(lockPath));
    }

    @Test
    void startupCheckDoesNotReportAWatcherThatNeverTakesTheLock() {
        assertFalse(TelegramWatcherLauncher.awaitRunning(Duration.ofMillis(250)));
    }

    @Test
    void stopOnExitStaysOffUntilTheWorkspaceAsksForIt() throws Exception {
        Path config = tempDir.resolve("telegram-watcher.properties");
        assertFalse(TelegramWatcherLauncher.stopOnExitEnabled(config));

        Properties properties = new Properties();
        properties.setProperty("stopOnExit", "true");
        try (OutputStream output = Files.newOutputStream(config)) {
            properties.store(output, "test");
        }

        assertTrue(TelegramWatcherLauncher.stopOnExitEnabled(config));
    }

    @Test
    void recordedWatcherMustBeTheSameExecutable() {
        Path devWatcher = tempDir.resolve("FrostguardNightlyDevWatcher.exe");
        Path nightlyWatcher = tempDir.resolve("FrostguardNightlyWatcher.exe");

        assertTrue(TelegramWatcherLauncher.sameExecutable(devWatcher.toString(), devWatcher.toString()));
        assertFalse(TelegramWatcherLauncher.sameExecutable(devWatcher.toString(), nightlyWatcher.toString()));
        assertFalse(TelegramWatcherLauncher.sameExecutable("", devWatcher.toString()));
    }

    @Test
    void nightlyDevClaimsTheBotFromTheOtherChannelWatchers() {
        Path own = tempDir.resolve("FrostguardNightlyDevWatcher.exe");
        String workspace = "C:\\frostguard\\workspaces\\nightly_dev\\default";

        assertTrue(TelegramWatcherLauncher.isOtherChannelWatcher(
                tempDir.resolve("FrostguardNightlyWatcher.exe").toString(), "", own, workspace));
        assertTrue(TelegramWatcherLauncher.isOtherChannelWatcher(
                tempDir.resolve("FrostguardWatcher.exe").toString(), "", own, workspace));
        assertFalse(TelegramWatcherLauncher.isOtherChannelWatcher(own.toString(), "", own, workspace));
        assertFalse(TelegramWatcherLauncher.isOtherChannelWatcher(
                tempDir.resolve("Frostguard Nightly Dev.exe").toString(), "", own, workspace));
        assertTrue(TelegramWatcherLauncher.isOtherChannelWatcher(
                "C:\\java\\java.exe",
                "java -cp app dev.frostguard.watcher.TelegramWatcher",
                own, workspace));
        assertFalse(TelegramWatcherLauncher.isOtherChannelWatcher(
                "C:\\java\\java.exe",
                "java dev.frostguard.watcher.TelegramWatcher " + workspace,
                own, workspace));
        assertEquals(tempDir.resolve("FrostguardNightlyWatcher.exe").toString(),
                TelegramWatcherLauncher.commandFromLine(
                        "\"" + tempDir.resolve("FrostguardNightlyWatcher.exe") + "\""));
    }

    @Test
    void refusesToStopALiveProcessThatIsNotTheRecordedWatcher() throws Exception {
        Path pidFile = tempDir.resolve("watcher.pid");
        Files.writeString(pidFile, ProcessHandle.current().pid() + "\n"
                + tempDir.resolve("not-the-watcher.exe") + "\n");

        assertFalse(TelegramWatcherLauncher.stopRecordedWatcher(pidFile));
        assertTrue(ProcessHandle.current().isAlive());
        assertTrue(Files.exists(pidFile));
    }
}
