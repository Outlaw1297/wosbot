package dev.frostguard.app.shared;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import dev.frostguard.api.runtime.RuntimeChannel;
import dev.frostguard.api.runtime.WorkspacePaths;

class DiagnosticSnapshotLinksTest {

    @TempDir
    Path tempDirectory;

    @Test
    void extractsBareAndPrefixedSnapshotPaths() {
        String path = "logs/snapshot/labyrinth/20261208T012135.541Z-deploy-incomplete-heroes.png";
        assertEquals(Optional.of(path), DiagnosticSnapshotLinks.extractRelativePath(path));
        assertEquals(Optional.of(path), DiagnosticSnapshotLinks.extractRelativePath(
                "task=Labyrinth | Deploy stayed open; snapshot=" + path));
        assertEquals(Optional.of("logs/snapshot/20260921T143012.483Z-initialize-play-store-redirect.png"),
                DiagnosticSnapshotLinks.extractRelativePath(
                        "logs/snapshot/20260921T143012.483Z-initialize-play-store-redirect.png"));
    }

    @Test
    void rejectsUnavailableOrForeignPaths() {
        assertTrue(DiagnosticSnapshotLinks.extractRelativePath("snapshot=unavailable").isEmpty());
        assertTrue(DiagnosticSnapshotLinks.extractRelativePath("logs/account_Dave_7.log").isEmpty());
        assertTrue(DiagnosticSnapshotLinks.extractRelativePath("../secret.png").isEmpty());
        assertTrue(DiagnosticSnapshotLinks.extractRelativePath(null).isEmpty());
    }

    @Test
    void resolvesExistingWorkspaceFilesOnly() throws Exception {
        WorkspacePaths workspace = new WorkspacePaths(tempDirectory, RuntimeChannel.DEVELOPMENT);
        String relative = "logs/snapshot/debugbreak/20261208T041200.000Z-error.png";
        Path file = workspace.root().resolve(relative);
        Files.createDirectories(file.getParent());
        Files.writeString(file, "png");

        assertEquals(Optional.of(file.normalize()),
                DiagnosticSnapshotLinks.resolveExisting(workspace, "snapshot=" + relative));
        assertTrue(DiagnosticSnapshotLinks.resolveExisting(workspace,
                "logs/snapshot/debugbreak/20261208T041200.000Z-missing.png").isEmpty());
    }
}
